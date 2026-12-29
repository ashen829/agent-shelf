package com.agentshelf.chat.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.agentgateway.MarketProduct;
import com.agentshelf.agentgateway.MarketplaceReader;
import com.agentshelf.chat.internal.application.AnswerWriter.Written;
import com.agentshelf.chat.internal.domain.AnswerCost;
import com.agentshelf.chat.internal.domain.ChatOwner;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.domain.QuestionText;
import com.agentshelf.chat.internal.domain.SuggestedItem;
import com.agentshelf.chat.internal.domain.TextSize;
import com.agentshelf.chat.internal.domain.TokenUsage;
import com.agentshelf.chat.internal.model.ChatModel;
import com.agentshelf.chat.internal.model.ChatModel.Exchange;
import com.agentshelf.chat.internal.model.ChatProperties;
import com.agentshelf.chat.internal.model.ClaudeChatModel;
import com.agentshelf.chat.internal.persistence.ChatLimits;
import com.agentshelf.chat.internal.persistence.ChatStore;
import com.agentshelf.chat.internal.persistence.ChatStore.Conversation;
import com.agentshelf.chat.internal.persistence.ChatStore.Question;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.TooManyRequestsException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The chat (ADR 0034): accepts a question if the limits allow it, has it answered, and keeps both.
 * No database connection is held while the model writes.
 */
@Service
public class ChatService {

  static final String BUYER = "BUYER";
  static final String VISITOR = "VISITOR";
  static final String ADDRESS = "ADDRESS";
  static final String MONTH = "MONTH";
  static final String BUYERS_DAY = "BUYERS_DAY";
  static final String VISITORS_MONTH = "VISITORS_MONTH";
  static final String VISITORS_DAY = "VISITORS_DAY";

  /**
   * Tokens one call reads at most, for setting money aside: the history, the question, what the
   * tools gave ({@link AnswerWriter#MAX_READ}), the instructions and what the model wrote before.
   */
  private static final int MAX_INPUT_TOKENS = 60_000;

  /**
   * How much of a chat the model reads again with each question, in tokens. The oldest answers are
   * left out first; people still see all of them.
   */
  static final int MAX_HISTORY = 15_000;

  /** An answer still "being written" after this long belongs to an instance that died. */
  private static final Duration GRACE = Duration.ofSeconds(30);

  private final ChatStore chats;
  private final ChatLimits limits;
  private final AnswerWriter writer;
  private final MarketplaceReader marketplace;
  private final ChatProperties settings;
  private final @Nullable ChatModel model;
  private final AnswerCost prices;
  private final BigDecimal highestStepCost;
  private final AnswerPlaces places;
  private final TransactionTemplate transactions;
  private final JsonMapper json;

  ChatService(
      ChatStore chats,
      ChatLimits limits,
      AnswerWriter writer,
      MarketplaceReader marketplace,
      ChatProperties settings,
      ObjectProvider<ChatModel> model,
      PlatformTransactionManager transactionManager,
      JsonMapper json,
      @Value("${agentshelf.marketplace.enabled:false}") boolean marketplaceOpen) {
    if (settings.enabled() && !marketplaceOpen) {
      throw new IllegalStateException(
          "The chat needs the marketplace: set AGENTSHELF_MARKETPLACE_ENABLED=true.");
    }
    this.chats = chats;
    this.limits = limits;
    this.writer = writer;
    this.marketplace = marketplace;
    this.settings = settings;
    this.model = settings.enabled() ? model.getObject() : null;
    ChatProperties.Pricing p = settings.pricing();
    this.prices =
        new AnswerCost(
            p.inputPerMillion(),
            p.outputPerMillion(),
            p.cacheReadMultiplier(),
            p.cacheWriteMultiplier());
    this.highestStepCost =
        prices.of(new TokenUsage(0, ClaudeChatModel.MAX_TOKENS, 0, MAX_INPUT_TOKENS));
    this.places = new AnswerPlaces(settings);
    this.transactions = new TransactionTemplate(transactionManager);
    this.json = json;
  }

  /**
   * Who asks.
   *
   * @param network the hashed network address of a visitor; null for buyers, who are not counted by
   *     address
   */
  public record Asker(ChatOwner owner, @Nullable String network) {}

  /** One counter of questions that has to have room. */
  private record Quota(String kind, String key, int perDay) {}

  /** One window of money that has to have room. */
  private record Purse(String kind, LocalDate window, BigDecimal limit) {}

  /** How many questions someone has left today. */
  public record Allowance(int left, int perDay) {}

  public record Answered(ChatView.Turn turn, int questionsLeft, boolean full) {}

  public Allowance allowance(Asker asker) {
    open(asker.owner());
    return new Allowance(left(asker, today(Instant.now())), quotas(asker).getFirst().perDay());
  }

  /** Someone who chatted without an account signed in: the chats come along. */
  public void move(ChatOwner.Visitor from, ChatOwner.Buyer to) {
    open(to);
    chats.move(from, to);
  }

  public Page<Conversation> chats(ChatOwner owner, int page, int size) {
    open(owner);
    return chats.conversations(owner, page, size);
  }

  /**
   * @throws NotFoundException if the owner has no such chat
   */
  public ChatView chat(ChatOwner owner, UUID id) {
    open(owner);
    Conversation chat = chats.conversation(owner, id).orElseThrow(ChatService::noChat);
    List<Question> questions = chats.questions(id);
    Map<UUID, MarketProduct> products = products(audience(owner), questions);
    List<ChatView.Turn> turns = new ArrayList<>();
    List<UUID> known = new ArrayList<>();
    Instant overdue = overdue(Instant.now());
    for (Question q : questions) {
      known.addAll(q.found());
      turns.add(turn(q, known, products, overdue));
    }
    return new ChatView(
        chat.id(),
        chat.title(),
        chat.createdAt(),
        turns,
        turns.size() >= settings.questionsPerChat());
  }

  public void delete(ChatOwner owner, UUID id) {
    open(owner);
    if (!chats.delete(owner, id)) {
      throw noChat();
    }
  }

  /**
   * Answers a question. Comes back when the answer is written and saved, also if it failed.
   *
   * @param chatId the chat to go on with, or null for a new one
   * @throws NotFoundException if the owner has no such chat
   * @throws DomainException if the text can't be a question, or the chat is full
   * @throws ConflictException if the chat's last answer is still being written
   * @throws TooManyRequestsException if a limit is reached
   */
  public Answered ask(Asker asker, @Nullable UUID chatId, String text, ChatListener listener) {
    ChatModel ai = open(asker.owner());
    MarketAudience audience = audience(asker.owner());
    QuestionText question = new QuestionText(text);
    if (!places.take(asker)) {
      throw busy();
    }
    try {
      Accepted accepted = accept(asker, chatId, question, ai.modelName());
      listener.started(accepted.chatId(), accepted.questionId(), accepted.title());
      List<Question> earlier = accepted.earlier();
      FoundProducts found =
          new FoundProducts(earlier.stream().flatMap(q -> q.found().stream()).toList());
      Written written = null;
      try {
        written =
            writer.write(
                ai.start(
                    ChatInstructions.text(audience),
                    ChatTools.specs(audience),
                    history(audience, earlier),
                    question.value()),
                found,
                audience,
                settings.answerTime(),
                listener);
      } finally {
        finish(asker, accepted, written, found);
      }
      Question saved =
          new Question(
              accepted.questionId(),
              earlier.size(),
              question.value(),
              written.status(),
              written.text(),
              found.added(),
              written.shown(),
              found.suggested(),
              accepted.at());
      List<UUID> known = new ArrayList<>();
      earlier.forEach(q -> known.addAll(q.found()));
      known.addAll(saved.found());
      ChatView.Turn turn =
          turn(saved, known, live(audience, mentioned(saved, known)), overdue(Instant.now()));
      return new Answered(
          turn, left(asker, accepted.day()), earlier.size() + 1 >= settings.questionsPerChat());
    } finally {
      places.free(asker);
    }
  }

  private record Accepted(
      UUID chatId,
      UUID questionId,
      String title,
      List<Question> earlier,
      Instant at,
      LocalDate day,
      BigDecimal reserved) {}

  /** All or nothing: a refused question costs neither a question nor money. */
  private Accepted accept(
      Asker asker, @Nullable UUID chatId, QuestionText question, String modelName) {
    ChatOwner owner = asker.owner();
    Instant now = Instant.now();
    LocalDate day = today(now);
    BigDecimal reserved = highestStepCost.multiply(BigDecimal.valueOf(AnswerWriter.MAX_STEPS));
    try {
      return Objects.requireNonNull(
          transactions.execute(status -> {
            UUID id = chatId == null ? Ids.newId() : chatId;
            String title = question.title();
            List<Question> earlier = List.of();
            if (chatId == null) {
              chats.create(owner, id, title, now);
            } else {
              title = chats.conversation(owner, id).orElseThrow(ChatService::noChat).title();
              chats.giveUp(id, overdue(now), now);
              earlier = chats.questions(id);
              if (earlier.size() >= settings.questionsPerChat()) {
                throw new DomainException("This chat is full. Start a new one to go on.");
              }
            }
            UUID questionId = Ids.newId();
            chats.ask(id, questionId, earlier.size(), question.value(), modelName, now);
            for (Quota q : quotas(asker)) {
              if (!limits.takeQuestion(q.kind(), q.key(), day, q.perDay())) {
                throw new TooManyRequestsException(
                    noQuestions(owner), secondsUntil(now, day.plusDays(1)));
              }
            }
            for (Purse p : purses(owner, day)) {
              if (!limits.reserve(p.kind(), p.window(), reserved, p.limit())) {
                throw new TooManyRequestsException(
                    noMoney(owner),
                    secondsUntil(
                        now,
                        p.kind().endsWith("_DAY") ? day.plusDays(1) : p.window().plusMonths(1)));
              }
            }
            return new Accepted(id, questionId, title, earlier, now, day, reserved);
          }));
    } catch (DuplicateKeyException e) {
      throw new ConflictException("The last answer is still being written. Wait for it.");
    }
  }

  /** Always in the same order, so that two questions never wait for each other. */
  private List<Quota> quotas(Asker asker) {
    return switch (asker.owner()) {
      case ChatOwner.Buyer b -> List.of(new Quota(BUYER, b.key(), settings.buyerQuestionsPerDay()));
      case ChatOwner.Visitor v ->
          List.of(
              new Quota(VISITOR, v.key(), settings.visitorQuestionsPerDay()),
              new Quota(
                  ADDRESS,
                  Objects.requireNonNull(asker.network()),
                  settings.networkQuestionsPerDay()));
    };
  }

  private List<Purse> purses(ChatOwner owner, LocalDate day) {
    LocalDate month = day.withDayOfMonth(1);
    Purse all = new Purse(MONTH, month, settings.monthlyBudgetUsd());
    return switch (owner) {
      case ChatOwner.Buyer b ->
          List.of(all, new Purse(BUYERS_DAY, day, settings.buyersDailyBudgetUsd()));
      case ChatOwner.Visitor v ->
          List.of(
              all,
              new Purse(VISITORS_MONTH, month, settings.visitorsMonthlyBudgetUsd()),
              new Purse(VISITORS_DAY, day, settings.visitorsDailyBudgetUsd()));
    };
  }

  private static String noQuestions(ChatOwner owner) {
    return switch (owner) {
      case ChatOwner.Buyer b ->
          "You have asked all your questions for today. You can go on tomorrow, or use the search"
              + " page.";
      case ChatOwner.Visitor v ->
          "The free questions for today are used up. Create a free buyer account to go on, or come"
              + " back tomorrow.";
    };
  }

  private static String noMoney(ChatOwner owner) {
    return switch (owner) {
      case ChatOwner.Buyer b -> "The chat is taking a break. The search page works as always.";
      case ChatOwner.Visitor v ->
          "The chat is taking a break for visitors. With a free buyer account you can search all"
              + " products.";
    };
  }

  private static TooManyRequestsException busy() {
    return new TooManyRequestsException("Many people are chatting. Try again in a moment.", 10);
  }

  private static MarketAudience audience(ChatOwner owner) {
    return switch (owner) {
      case ChatOwner.Buyer b -> MarketAudience.BUYER;
      case ChatOwner.Visitor v -> MarketAudience.VISITOR;
    };
  }

  /** {@code written} is null when something unexpected broke: then the highest cost stays. */
  private void finish(
      Asker asker, Accepted accepted, @Nullable Written written, FoundProducts found) {
    Instant now = Instant.now();
    transactions.executeWithoutResult(status -> {
      BigDecimal cost =
          written == null
              ? accepted.reserved()
              : prices
                  .of(written.usage())
                  .add(highestStepCost.multiply(BigDecimal.valueOf(written.unknownCalls())));
      chats.finish(
          accepted.questionId(),
          written == null ? QuestionStatus.FAILED : written.status(),
          written == null ? "" : written.text(),
          found.added(),
          written == null ? List.of() : written.shown(),
          found.suggested(),
          written == null ? TokenUsage.NONE : written.usage(),
          cost,
          now);
      // The counters first and then the money, as in accept: two questions never wait for each
      // other.
      if (cameToNothing(written)) {
        for (Quota q : quotas(asker)) {
          limits.returnQuestion(q.kind(), q.key(), accepted.day());
        }
      }
      for (Purse p : purses(asker.owner(), accepted.day())) {
        limits.settle(p.kind(), p.window(), accepted.reserved(), cost);
      }
    });
  }

  /**
   * The provider never answered, so the question is given back. Once it did, the question counts,
   * whatever became of it: otherwise people could ask without end by making answers fail.
   */
  private static boolean cameToNothing(@Nullable Written written) {
    return written != null
        && written.status() == QuestionStatus.FAILED
        && written.usage().equals(TokenUsage.NONE);
  }

  /** Earlier answers as the model reads them, with the products they showed as they are today. */
  private List<Exchange> history(MarketAudience audience, List<Question> earlier) {
    Map<UUID, MarketProduct> products = products(audience, earlier);
    List<Exchange> history = new ArrayList<>();
    List<UUID> known = new ArrayList<>();
    for (Question q : earlier) {
      known.addAll(q.found());
      if (q.status() != QuestionStatus.ANSWERED) {
        continue;
      }
      List<Map<String, Object>> shown = new ArrayList<>();
      for (int number : q.shown()) {
        MarketProduct product = products.get(known.get(number - 1));
        if (product != null) {
          shown.add(ChatTools.described(product, number, audience));
        }
      }
      StringBuilder answer = new StringBuilder(q.answer());
      if (!shown.isEmpty()) {
        answer.append("\n\nProducts shown (data): ").append(json.writeValueAsString(shown));
      }
      if (!q.suggested().isEmpty()) {
        answer.append("\n\nRequest suggested (data): ");
        answer.append(
            json.writeValueAsString(
                q.suggested().stream()
                    .map(i -> Map.of("product", "p" + i.product(), "quantity", i.quantity()))
                    .toList()));
      }
      history.add(new Exchange(q.text(), answer.toString()));
    }
    return newest(history);
  }

  private static List<Exchange> newest(List<Exchange> history) {
    int from = history.size();
    int tokens = 0;
    while (from > 0) {
      Exchange e = history.get(from - 1);
      tokens += TextSize.tokens(e.question()) + TextSize.tokens(e.answer());
      if (tokens > MAX_HISTORY) {
        break;
      }
      from--;
    }
    return List.copyOf(history.subList(from, history.size()));
  }

  private Map<UUID, MarketProduct> products(MarketAudience audience, List<Question> questions) {
    List<UUID> known = new ArrayList<>();
    List<UUID> shown = new ArrayList<>();
    for (Question q : questions) {
      known.addAll(q.found());
      shown.addAll(mentioned(q, known));
    }
    return live(audience, shown);
  }

  private Map<UUID, MarketProduct> live(MarketAudience audience, Collection<UUID> ids) {
    return ids.isEmpty()
        ? Map.of()
        : marketplace.products(audience, ids).stream()
            .collect(Collectors.toMap(MarketProduct::id, Function.identity()));
  }

  /** The products the answer shows or suggests, each once. */
  private static List<UUID> mentioned(Question q, List<UUID> known) {
    return Stream.concat(q.shown().stream(), q.suggested().stream().map(SuggestedItem::product))
        .distinct()
        .map(number -> known.get(number - 1))
        .toList();
  }

  private static ChatView.Turn turn(
      Question q, List<UUID> known, Map<UUID, MarketProduct> products, Instant overdue) {
    List<UUID> mentioned = mentioned(q, known);
    List<MarketProduct> cards =
        q.shown().stream()
            .map(number -> products.get(known.get(number - 1)))
            .filter(Objects::nonNull)
            .toList();
    List<ChatView.Suggested> suggested = new ArrayList<>();
    for (SuggestedItem item : q.suggested()) {
      MarketProduct product = products.get(known.get(item.product() - 1));
      if (product != null) {
        suggested.add(new ChatView.Suggested(product, item.quantity()));
      }
    }
    boolean lost = q.status() == QuestionStatus.ANSWERING && q.askedAt().isBefore(overdue);
    return new ChatView.Turn(
        q.id(),
        q.text(),
        lost ? QuestionStatus.FAILED : q.status(),
        q.answer(),
        cards,
        suggested,
        (int) mentioned.stream().filter(id -> !products.containsKey(id)).count(),
        q.askedAt());
  }

  private int left(Asker asker, LocalDate day) {
    return quotas(asker).stream()
        .mapToInt(q -> Math.max(0, q.perDay() - limits.questions(q.kind(), q.key(), day)))
        .min()
        .orElse(0);
  }

  private Instant overdue(Instant now) {
    return now.minus(settings.answerTime()).minus(GRACE);
  }

  private ChatModel open(ChatOwner owner) {
    if (model == null || (owner instanceof ChatOwner.Visitor && !settings.visitorsEnabled())) {
      throw new NotFoundException("The chat is not open.");
    }
    return model;
  }

  private static LocalDate today(Instant now) {
    return LocalDate.ofInstant(now, ZoneOffset.UTC);
  }

  private static long secondsUntil(Instant now, LocalDate day) {
    return Duration.between(now, day.atStartOfDay(ZoneOffset.UTC).toInstant()).toSeconds() + 1;
  }

  private static NotFoundException noChat() {
    return new NotFoundException("This chat does not exist.");
  }
}

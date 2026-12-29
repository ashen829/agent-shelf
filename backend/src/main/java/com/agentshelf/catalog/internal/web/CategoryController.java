package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.CategoryService;
import com.agentshelf.catalog.internal.application.CategoryTemplates;
import com.agentshelf.catalog.internal.application.CategoryTemplates.Template;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Categories", description = "The signed-in supplier's categories and field templates")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class CategoryController {

  private final CategoryService categories;
  private final CategoryTemplates templates;
  private final IdentityApi identity;

  CategoryController(
      CategoryService categories, CategoryTemplates templates, IdentityApi identity) {
    this.categories = categories;
    this.templates = templates;
    this.identity = identity;
  }

  @Operation(
      operationId = "listCategories",
      summary = "One page of categories, by name, with their field and product counts")
  @ApiResponse(responseCode = "200", description = "A page of categories")
  @GetMapping("/categories")
  CategorySummaryPage list(
      @Parameter(description = "Only categories that are not under another one")
          @RequestParam(defaultValue = "false")
          boolean topOnly,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
    return CategorySummaryPage.from(categories.list(user(), topOnly, page, size));
  }

  @Operation(operationId = "getCategory", summary = "One category with its field template")
  @ApiResponse(responseCode = "200", description = "The category")
  @ApiResponse(
      responseCode = "404",
      description = "No such category for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/categories/{id}")
  CategoryResponse get(@PathVariable UUID id) {
    return CategoryResponse.from(categories.get(user(), id));
  }

  @Operation(operationId = "createCategory", summary = "Add a category with its field template")
  @ApiResponse(responseCode = "201", description = "Created")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Another category already uses this name",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "A rule is broken, for example a repeated field key or a third level",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/categories")
  @ResponseStatus(HttpStatus.CREATED)
  CategoryResponse create(@Valid @RequestBody CategoryRequest body) {
    return CategoryResponse.from(
        categories.create(user(), body.name(), body.parentId(), body.definitions()));
  }

  @Operation(
      operationId = "updateCategory",
      summary = "Rename a category and replace its field template")
  @ApiResponse(responseCode = "200", description = "Saved")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "No such category for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Name already used, or someone else saved this category first",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "A rule is broken, for example a repeated field key or a third level",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PutMapping("/categories/{id}")
  CategoryResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRequest body) {
    Long version = body.version();
    if (version == null) {
      throw new DomainException("Send the version you loaded when editing a category.");
    }
    return CategoryResponse.from(
        categories.update(user(), id, version, body.name(), body.parentId(), body.definitions()));
  }

  @Operation(
      operationId = "deleteCategory",
      summary = "Delete a category that has no products and no subcategories")
  @ApiResponse(responseCode = "204", description = "Deleted")
  @ApiResponse(
      responseCode = "404",
      description = "No such category for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Products still use this category, or it has subcategories",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @DeleteMapping("/categories/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id) {
    categories.delete(user(), id);
  }

  @Operation(
      operationId = "listCategoryTemplates",
      summary = "Starter templates (vehicles, groceries and more) to copy into a category")
  @ApiResponse(responseCode = "200", description = "A page of templates, by name")
  @GetMapping("/category-templates")
  CategoryTemplatePage listTemplates(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
    List<Template> all = templates.all();
    int from = (int) Math.min((long) page * size, all.size());
    int to = Math.min(from + size, all.size());
    Page<Template> slice =
        new PageImpl<>(all.subList(from, to), PageRequest.of(page, size), all.size());
    return CategoryTemplatePage.from(slice);
  }

  private CurrentUser user() {
    return identity.currentUser();
  }
}

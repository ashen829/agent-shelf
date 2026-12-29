import { BuyerQuote } from '../../api/generated/models';

/** What a quote's status means to the buyer. */
export const QUOTE_LABELS: Record<BuyerQuote['status'], string> = {
  PENDING: 'Waiting for the supplier',
  OFFERED: 'Offer to answer',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  DECLINED: 'You declined',
  EXPIRED: 'Expired',
};

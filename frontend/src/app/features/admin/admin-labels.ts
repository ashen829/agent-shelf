import { ReportResponse, ReviewItem } from '../../api/generated/models';
import { StatusTone } from '../../shared/status-chip/status-chip';

/** A listing's status in the words staff use. */
export const LISTING_STATUS: Record<ReviewItem['status'], { label: string; tone: StatusTone }> = {
  DRAFT: { label: 'Draft', tone: 'neutral' },
  IN_REVIEW: { label: 'Waiting for a check', tone: 'waiting' },
  LISTED: { label: 'Public', tone: 'success' },
  UNLISTED: { label: 'Taken down', tone: 'neutral' },
  SUSPENDED: { label: 'Suspended', tone: 'danger' },
};

/** Why a buyer reported something. */
export const REPORT_REASONS: Record<ReportResponse['reason'], string> = {
  WRONG_INFORMATION: 'Wrong information',
  FAKE_COMPANY: 'Not a real company',
  NOT_ALLOWED: 'Product not allowed',
  OFFENSIVE: 'Offensive',
  OTHER: 'Something else',
};

const ACTIONS: Record<string, string> = {
  ADMIN_INVITED: 'Invited an admin',
  ADMIN_JOINED: 'Joined as an admin',
  ADMIN_DISABLED: 'Disabled an admin',
  LISTING_APPROVED: 'Approved a listing',
  LISTING_SENT_BACK: 'Sent a listing back',
  LISTING_SUSPENDED: 'Suspended a listing',
  LISTING_SUSPENSION_LIFTED: 'Lifted a suspension',
  BUYER_SUSPENDED: 'Suspended a buyer',
  BUYER_SUSPENSION_LIFTED: 'Lifted a buyer’s suspension',
  REPORT_CLOSED: 'Closed a report',
};

/** A log line's action in words; one this version doesn't know yet is shown as it is. */
export function actionLabel(action: string): string {
  return ACTIONS[action] ?? action;
}

/** The exact local time: the log is evidence, so "yesterday" is not enough. */
export function exactTime(iso: string): string {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}

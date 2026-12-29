import { computed, inject, Injectable, signal } from '@angular/core';
import { AccountResponse, LoginRequest, SignupRequest } from '../../api/generated/models';
import { AuthApi } from '../../api/generated/services';
import { expectsUnauthenticated } from './auth-context';

type AuthState =
  | { readonly status: 'unknown' }
  | { readonly status: 'signed-out' }
  | { readonly status: 'signed-in'; readonly account: AccountResponse };

/** The signed-in account. The session itself lives in an HttpOnly cookie the app can't read. */
@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly api = inject(AuthApi);
  private readonly state = signal<AuthState>({ status: 'unknown' });

  private loading?: Promise<void>;

  readonly account = computed(() => {
    const state = this.state();
    return state.status === 'signed-in' ? state.account : null;
  });
  readonly isSignedIn = computed(() => this.state().status === 'signed-in');

  /** Asks who is signed in, unless that is known already. */
  async load(): Promise<void> {
    if (this.state().status === 'unknown') {
      await (this.loading ??= this.refresh());
    }
  }

  /** Asks the backend who is signed in. Any failure, including no network, means signed out. */
  async refresh(): Promise<void> {
    try {
      this.signedIn(await this.api.me(undefined, expectsUnauthenticated()));
    } catch {
      this.clear();
    }
  }

  async login(body: LoginRequest): Promise<void> {
    this.signedIn(await this.api.login({ body }, expectsUnauthenticated()));
  }

  /** Starts a sign-up. Nothing is signed in yet: the account comes with the emailed link. */
  async signup(body: SignupRequest): Promise<void> {
    await this.api.signup({ body });
  }

  /** Finishes a sign-up with the token from the emailed link and a password, and signs in. */
  async verifyEmail(token: string, password: string, termsVersion: string | null): Promise<void> {
    this.signedIn(await this.api.verifyEmail({ body: { token, password, termsVersion } }));
  }

  async acceptTerms(version: string): Promise<void> {
    this.signedIn(await this.api.acceptTerms({ body: { version } }));
  }

  /** Asks for a link to choose a new password. Never tells whether there is an account. */
  async forgotPassword(email: string): Promise<void> {
    await this.api.forgotPassword({ body: { email } });
  }

  /** Saves a new password. The server ends every session of the account, also one in this browser. */
  async resetPassword(token: string, password: string): Promise<void> {
    await this.api.resetPassword({ body: { token, password } });
    this.clear();
  }

  async logout(): Promise<void> {
    try {
      await this.api.logout();
    } finally {
      this.clear();
    }
  }

  clear(): void {
    this.state.set({ status: 'signed-out' });
  }

  private signedIn(account: AccountResponse): void {
    this.state.set({ status: 'signed-in', account });
  }
}

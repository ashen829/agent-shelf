import { inject, Injectable, signal } from '@angular/core';
import { BuyerProfileRequest, BuyerResponse, BuyerSignupRequest } from '../../api/generated/models';
import { AuthApi, BuyersApi } from '../../api/generated/services';
import { expectsUnauthenticated } from '../auth/auth-context';
import { AuthStore } from '../auth/auth-store';

/** The signed-in buyer (ADR 0028). A browser has one session: signing in here ends a supplier's. */
@Injectable({ providedIn: 'root' })
export class BuyerStore {
  private readonly api = inject(BuyersApi);
  private readonly auth = inject(AuthApi);
  private readonly suppliers = inject(AuthStore);

  private readonly state = signal<BuyerResponse | null>(null);
  readonly buyer = this.state.asReadonly();

  /** Asks the backend who is signed in. Any failure means nobody is. */
  async refresh(): Promise<boolean> {
    try {
      this.state.set(await this.api.getBuyer(undefined, expectsUnauthenticated()));
    } catch {
      this.state.set(null);
    }
    return this.state() !== null;
  }

  async login(email: string, password: string): Promise<void> {
    const body = { email, password };
    this.signedIn(await this.api.logInBuyer({ body }, expectsUnauthenticated()));
  }

  /** Nothing is signed in yet: the account comes with the emailed link. */
  async signup(body: BuyerSignupRequest): Promise<void> {
    await this.api.signUpBuyer({ body });
  }

  async verifyEmail(token: string, password: string, termsVersion: string | null): Promise<void> {
    this.signedIn(await this.api.verifyBuyerEmail({ body: { token, password, termsVersion } }));
  }

  async acceptTerms(version: string): Promise<void> {
    this.state.set(await this.api.acceptBuyerTerms({ body: { version } }));
  }

  async forgotPassword(email: string): Promise<void> {
    await this.api.forgotBuyerPassword({ body: { email } });
  }

  async resetPassword(token: string, password: string): Promise<void> {
    await this.api.resetBuyerPassword({ body: { token, password } });
    this.state.set(null);
  }

  async update(body: BuyerProfileRequest): Promise<BuyerResponse> {
    const saved = await this.api.updateBuyer({ body });
    this.state.set(saved);
    return saved;
  }

  async logout(): Promise<void> {
    try {
      await this.auth.logout();
    } finally {
      this.state.set(null);
    }
  }

  private signedIn(buyer: BuyerResponse): void {
    this.state.set(buyer);
    this.suppliers.clear();
  }
}

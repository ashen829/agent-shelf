import { inject, Injectable, signal } from '@angular/core';
import { AdminMe } from '../../api/generated/models';
import { AdminAuthApi, AuthApi } from '../../api/generated/services';
import { expectsUnauthenticated } from '../auth/auth-context';
import { AuthStore } from '../auth/auth-store';

/** The signed-in member of our own staff (ADR 0029): never a supplier's user. */
@Injectable({ providedIn: 'root' })
export class AdminStore {
  private readonly api = inject(AdminAuthApi);
  private readonly auth = inject(AuthApi);
  private readonly suppliers = inject(AuthStore);

  private readonly state = signal<AdminMe | null>(null);
  readonly admin = this.state.asReadonly();

  /** Asks the backend who is signed in. Any failure means nobody is. */
  async refresh(): Promise<boolean> {
    try {
      this.state.set(await this.api.adminMe(undefined, expectsUnauthenticated()));
    } catch {
      this.state.set(null);
    }
    return this.state() !== null;
  }

  /** Step one: the password. Returns the token that belongs to the emailed code. */
  async start(email: string, password: string): Promise<string> {
    const body = { email, password };
    return (await this.api.startAdminLogin({ body }, expectsUnauthenticated())).token;
  }

  /** Step two: the code. It replaces a supplier's session in this browser. */
  async finish(token: string, code: string): Promise<void> {
    const body = { token, code };
    this.state.set(await this.api.finishAdminLogin({ body }, expectsUnauthenticated()));
    this.suppliers.clear();
  }

  async acceptInvite(token: string, password: string): Promise<void> {
    await this.api.acceptAdminInvite({ body: { token, password } });
  }

  async logout(): Promise<void> {
    try {
      await this.auth.logout();
    } finally {
      this.state.set(null);
    }
  }
}

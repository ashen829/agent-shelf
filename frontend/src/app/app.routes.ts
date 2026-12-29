import { Routes } from '@angular/router';
import { adminGuard } from './core/admin/admin-guard';
import { buyerGuard } from './core/buyer/buyer-guard';
import { authGuard, guestGuard } from './core/auth/auth-guards';
import { sessionGuard } from './core/auth/session-guard';
import { unsavedChangesGuard } from './shared/unsaved-changes/unsaved-changes-guard';

/**
 * The public website (ADR 0031): its fixed pages are listed in app.routes.server.ts too. The shop
 * (ADR 0035) is drawn in the browser.
 */
const website: Routes = [
  {
    path: '',
    pathMatch: 'full',
    title: 'AgentShelf · Wholesale products from checked suppliers',
    loadComponent: () => import('./features/website/home/home').then((m) => m.Home),
  },
  {
    path: 'for-suppliers',
    title: 'For suppliers · AgentShelf',
    loadComponent: () => import('./features/website/suppliers/suppliers').then((m) => m.Suppliers),
  },
  {
    path: 'for-buyers',
    title: 'For buyers: connect Claude or ChatGPT · AgentShelf',
    loadComponent: () => import('./features/website/buyers/buyers').then((m) => m.Buyers),
  },
  {
    path: 'chat',
    title: 'Find products by chat · AgentShelf',
    loadComponent: () => import('./features/website/chat/visitor-chat').then((m) => m.VisitorChat),
  },
  {
    path: 'shop',
    title: 'All products · AgentShelf',
    loadComponent: () => import('./features/shop/search/shop-search').then((m) => m.ShopSearch),
  },
  {
    path: 'shop/categories',
    title: 'Categories · AgentShelf',
    loadComponent: () =>
      import('./features/shop/categories/shop-categories').then((m) => m.ShopCategories),
  },
  {
    path: 'shop/compare',
    title: 'Compare products · AgentShelf',
    data: { audience: 'visitor' },
    loadComponent: () => import('./features/compare/compare-page').then((m) => m.ComparePage),
  },
  {
    path: 'shop/products/:id',
    title: 'Product · AgentShelf',
    loadComponent: () => import('./features/shop/product/shop-product').then((m) => m.ShopProduct),
  },
  {
    path: 'shop/suppliers',
    title: 'Suppliers · AgentShelf',
    loadComponent: () =>
      import('./features/shop/suppliers/shop-suppliers').then((m) => m.ShopSuppliers),
  },
  {
    path: 'shop/suppliers/:id',
    title: 'Supplier · AgentShelf',
    loadComponent: () =>
      import('./features/shop/supplier/shop-supplier').then((m) => m.ShopSupplier),
  },
  {
    path: 'how-results-work',
    title: 'How results work · AgentShelf',
    loadComponent: () => import('./features/website/results/results').then((m) => m.Results),
  },
  {
    path: 'contact',
    title: 'Contact · AgentShelf',
    loadComponent: () => import('./features/website/contact/contact').then((m) => m.Contact),
  },
];

/** Everything behind a login, and the logins themselves. */
const app: Routes = [
  {
    path: 'login',
    title: 'Log in · AgentShelf',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: 'signup',
    title: 'Sign up · AgentShelf',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/signup/signup').then((m) => m.Signup),
  },
  {
    path: 'verify-email',
    title: 'Finish signing up · AgentShelf',
    loadComponent: () =>
      import('./features/auth/verify-email/verify-email').then((m) => m.VerifyEmail),
  },
  {
    path: 'forgot-password',
    title: 'Forgot password · AgentShelf',
    data: { audience: 'supplier' },
    loadComponent: () =>
      import('./features/auth/forgot-password/forgot-password').then((m) => m.ForgotPassword),
  },
  {
    path: 'reset-password',
    title: 'Choose a new password · AgentShelf',
    data: { audience: 'supplier' },
    loadComponent: () =>
      import('./features/auth/reset-password/reset-password').then((m) => m.ResetPassword),
  },
  // The staff console (ADR 0029): its own accounts, login and pages, loaded only when opened.
  {
    path: 'admin/login',
    title: 'Staff log in · AgentShelf',
    loadComponent: () =>
      import('./features/admin/admin-login/admin-login').then((m) => m.AdminLogin),
  },
  {
    path: 'admin/accept-invite',
    title: 'Join the staff · AgentShelf',
    loadComponent: () =>
      import('./features/admin/accept-invite/accept-invite').then((m) => m.AcceptInvite),
  },
  {
    path: 'admin',
    loadComponent: () =>
      import('./features/admin/admin-shell/admin-shell').then((m) => m.AdminShell),
    canActivate: [adminGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'listings' },
      {
        path: 'listings',
        title: 'Listings · AgentShelf staff',
        loadComponent: () =>
          import('./features/admin/review-list/review-list').then((m) => m.ReviewList),
      },
      {
        path: 'listings/:id',
        title: 'Listing · AgentShelf staff',
        loadComponent: () =>
          import('./features/admin/review-detail/review-detail').then((m) => m.ReviewDetail),
      },
      {
        path: 'reports',
        title: 'Reports · AgentShelf staff',
        loadComponent: () =>
          import('./features/admin/report-list/report-list').then((m) => m.ReportList),
      },
      {
        path: 'buyers',
        title: 'Buyers · AgentShelf staff',
        loadComponent: () =>
          import('./features/admin/buyer-list/buyer-list').then((m) => m.BuyerList),
      },
      {
        path: 'team',
        title: 'Admins · AgentShelf staff',
        loadComponent: () =>
          import('./features/admin/admin-team/admin-team').then((m) => m.AdminTeam),
      },
      {
        path: 'log',
        title: 'Log · AgentShelf staff',
        loadComponent: () => import('./features/admin/admin-log/admin-log').then((m) => m.AdminLog),
      },
    ],
  },
  // Buyers (ADR 0028): their own accounts and pages. The API answers 404 while the marketplace is off.
  {
    path: 'buyer/login',
    title: 'Buyer log in · AgentShelf',
    loadComponent: () =>
      import('./features/buyer/buyer-login/buyer-login').then((m) => m.BuyerLogin),
  },
  {
    path: 'buyer/signup',
    title: 'Create a buyer account · AgentShelf',
    loadComponent: () =>
      import('./features/buyer/buyer-signup/buyer-signup').then((m) => m.BuyerSignup),
  },
  {
    path: 'buyer/verify-email',
    title: 'Finish signing up · AgentShelf',
    loadComponent: () =>
      import('./features/buyer/buyer-verify/buyer-verify').then((m) => m.BuyerVerify),
  },
  {
    path: 'buyer/forgot-password',
    title: 'Forgot password · AgentShelf',
    data: { audience: 'buyer' },
    loadComponent: () =>
      import('./features/auth/forgot-password/forgot-password').then((m) => m.ForgotPassword),
  },
  {
    path: 'buyer/reset-password',
    title: 'Choose a new password · AgentShelf',
    data: { audience: 'buyer' },
    loadComponent: () =>
      import('./features/auth/reset-password/reset-password').then((m) => m.ResetPassword),
  },
  {
    path: 'buyer/connect',
    title: 'Connect an assistant · AgentShelf',
    loadComponent: () =>
      import('./features/buyer/buyer-connect/buyer-connect').then((m) => m.BuyerConnect),
  },
  {
    path: 'buyer',
    loadComponent: () =>
      import('./features/buyer/buyer-shell/buyer-shell').then((m) => m.BuyerShell),
    canActivate: [buyerGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'search' },
      {
        path: 'search',
        title: 'Find products · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-search/market-search').then((m) => m.MarketSearch),
      },
      {
        path: 'chat',
        title: 'Chat · AgentShelf',
        loadComponent: () => import('./features/chat/chat').then((m) => m.Chat),
      },
      {
        path: 'products/:id',
        title: 'Product · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-product/market-product').then((m) => m.MarketProduct),
      },
      {
        path: 'compare',
        title: 'Compare products · AgentShelf',
        data: { audience: 'buyer' },
        loadComponent: () => import('./features/compare/compare-page').then((m) => m.ComparePage),
      },
      {
        path: 'request',
        title: 'Your request · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-request/market-request').then((m) => m.MarketRequest),
      },
      {
        path: 'saved',
        title: 'Saved products · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-saved/market-saved').then((m) => m.MarketSaved),
      },
      {
        path: 'quotes',
        title: 'Quotes · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-quotes/market-quotes').then((m) => m.MarketQuotes),
      },
      {
        path: 'quotes/:id',
        title: 'Quote · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/market-quote/market-quote').then((m) => m.MarketQuote),
      },
      {
        path: 'account',
        title: 'Your account · AgentShelf',
        loadComponent: () =>
          import('./features/buyer/buyer-account/buyer-account').then((m) => m.BuyerAccount),
      },
    ],
  },
  {
    path: '',
    // Loaded after sign-in, like the pages: the login page never downloads the menu (ADR 0019).
    loadComponent: () => import('./core/layout/shell/shell').then((m) => m.Shell),
    canActivate: [authGuard],
    children: [
      {
        path: 'dashboard',
        title: 'Dashboard · AgentShelf',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'catalog',
        title: 'Catalog · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/product-list/product-list').then((m) => m.ProductList),
      },
      {
        path: 'catalog/new',
        title: 'Add product · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/product-form/product-form').then((m) => m.ProductForm),
      },
      // Before 'catalog/:id', so "import" and "imports" are not read as product IDs.
      {
        path: 'catalog/import',
        title: 'Import a price list · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/imports/import-upload/import-upload').then(
            (m) => m.ImportUpload,
          ),
      },
      {
        path: 'catalog/imports',
        title: 'Imports · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/imports/import-history/import-history').then(
            (m) => m.ImportHistory,
          ),
      },
      {
        path: 'catalog/imports/:id',
        title: 'Import · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/imports/import-detail/import-detail').then(
            (m) => m.ImportDetail,
          ),
      },
      {
        path: 'categories',
        title: 'Categories · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/categories/category-list/category-list').then(
            (m) => m.CategoryList,
          ),
      },
      // Before 'categories/:id', so "new" is not read as a category ID.
      {
        path: 'categories/new',
        title: 'New category · AgentShelf',
        canDeactivate: [unsavedChangesGuard],
        loadComponent: () =>
          import('./features/catalog/categories/category-form/category-form').then(
            (m) => m.CategoryForm,
          ),
      },
      {
        path: 'categories/:id',
        title: 'Edit category · AgentShelf',
        canDeactivate: [unsavedChangesGuard],
        loadComponent: () =>
          import('./features/catalog/categories/category-form/category-form').then(
            (m) => m.CategoryForm,
          ),
      },
      {
        path: 'rules',
        title: 'Rules · AgentShelf',
        loadComponent: () =>
          import('./features/rules/rules-settings/rules-settings').then((m) => m.RulesSettings),
      },
      {
        path: 'quotes',
        title: 'Quotes · AgentShelf',
        loadComponent: () =>
          import('./features/quotes/quotes-inbox/quotes-inbox').then((m) => m.QuotesInbox),
      },
      {
        path: 'insights',
        title: 'Insights · AgentShelf',
        loadComponent: () =>
          import('./features/insights/insights-page/insights-page').then((m) => m.InsightsPage),
      },
      {
        path: 'agent-access',
        title: 'Agent access · AgentShelf',
        loadComponent: () =>
          import('./features/agents/agent-access/agent-access').then((m) => m.AgentAccess),
      },
      {
        path: 'marketplace',
        title: 'Marketplace · AgentShelf',
        canDeactivate: [unsavedChangesGuard],
        loadComponent: () =>
          import('./features/marketplace/listing/listing').then((m) => m.Listing),
      },
      {
        path: 'suggestions',
        title: 'AI suggestions · AgentShelf',
        loadComponent: () =>
          import('./features/review/suggestions-review/suggestions-review').then(
            (m) => m.SuggestionsReview,
          ),
      },
      {
        path: 'catalog/:id/prices',
        title: 'Quantity prices · AgentShelf',
        loadComponent: () =>
          import('./features/rules/price-tiers/price-tiers').then((m) => m.PriceTiers),
      },
      {
        path: 'catalog/:id',
        title: 'Edit product · AgentShelf',
        loadComponent: () =>
          import('./features/catalog/product-form/product-form').then((m) => m.ProductForm),
      },
    ],
  },
];

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./features/website/shell/website-shell').then((m) => m.WebsiteShell),
    children: website,
  },
  { path: '', canActivate: [sessionGuard], children: app },
  {
    path: '**',
    title: 'Page not found · AgentShelf',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];

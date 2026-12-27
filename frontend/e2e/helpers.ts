import {randomUUID} from 'node:crypto';
import {APIRequestContext, expect, Page, request as playwrightRequest, test} from '@playwright/test';

export interface TestAccount {
  username: string;
  email: string;
  password: string;
}

/** Génère un compte unique, pour que les tests lancés en parallèle ne se gênent pas (email déjà utilisé -> 409). */
export function newTestAccount(): TestAccount {
  const id = randomUUID();
  return {
    username: `e2e-${id.slice(0, 8)}`,
    email: `e2e-${id}@test.com`,
    password: 'password123',
  };
}

/**
 * Ouvre la popup d'authentification, qui s'ouvre sur le formulaire d'inscription.
 * MatDialog donne le focus au premier champ à la fin de son animation : on l'attend, sinon
 * ce focus peut arriver pendant la saisie d'un autre champ et le texte part dans le premier.
 */
export async function openRegisterForm(page: Page): Promise<void> {
  await page.goto('/');
  // Pas besoin d'attendre l'invité : depuis la phase 0d, une réponse tardive de /guest
  // n'écrase plus le compte connecté entre-temps.
  await page.getByTestId('open-auth-dialog').click();
  await expect(page.getByTestId('username-register-input')).toBeFocused();
}

/** Attend que l'app ait créé le compte invité d'un visiteur arrivé sans token. */
export async function waitForGuest(page: Page): Promise<void> {
  await expect(page.getByTestId('guest-label')).toBeVisible();
}

/** Nom du cookie HttpOnly qui porte le token (SEC-06). */
export const TOKEN_COOKIE = 'token_bingbang';

/**
 * Token rangé dans le navigateur (null si aucun).
 * Depuis SEC-06, c'est un cookie HttpOnly : le JavaScript de la page ne peut pas le lire,
 * mais Playwright, lui, voit tous les cookies du navigateur.
 */
export async function storedToken(page: Page): Promise<string | null> {
  const cookies = await page.context().cookies();
  return cookies.find(cookie => cookie.name === TOKEN_COOKIE)?.value ?? null;
}

/** Remet un token dans le navigateur, comme le ferait quelqu'un qui l'aurait copié. */
export async function setStoredToken(page: Page, token: string): Promise<void> {
  await page.context().addCookies([{
    name: TOKEN_COOKIE, value: token, domain: 'localhost', path: '/api',
    httpOnly: true, secure: true, sameSite: 'Lax',
  }]);
}

/**
 * En-tête CSRF à joindre aux POST, PUT et DELETE faits directement par l'API.
 * Dans l'app, Angular le fait tout seul ; ici on recopie nous-mêmes le cookie XSRF-TOKEN
 * (récupéré au besoin par un premier GET) dans l'en-tête X-XSRF-TOKEN.
 */
export async function csrfHeaders(request: APIRequestContext): Promise<Record<string, string>> {
  let xsrf = await apiCookie(request, 'XSRF-TOKEN');
  if (!xsrf) {
    await request.get('/api/auth/me');
    xsrf = await apiCookie(request, 'XSRF-TOKEN');
  }
  expect(xsrf, 'le back doit poser le cookie XSRF-TOKEN').toBeTruthy();
  return {'X-XSRF-TOKEN': xsrf!};
}

/** Valeur d'un cookie gardé par un client de l'API (null si aucun). */
export async function apiCookie(request: APIRequestContext, name: string): Promise<string | null> {
  const {cookies} = await request.storageState();
  return cookies.find(cookie => cookie.name === name)?.value ?? null;
}

/**
 * Un client de l'API à part, avec ses propres cookies : l'équivalent d'un autre navigateur.
 * À fermer avec dispose() à la fin du test.
 */
export async function newApiClient(): Promise<APIRequestContext> {
  return playwrightRequest.newContext({baseURL: test.info().project.use.baseURL});
}

/** Crée un compte depuis la popup d'authentification. */
export async function registerFromUi(page: Page, account: TestAccount): Promise<void> {
  await openRegisterForm(page);
  await page.getByTestId('username-register-input').fill(account.username);
  await page.getByTestId('email-register-input').fill(account.email);
  await page.getByTestId('password-register-input').fill(account.password);
  await page.getByTestId('register-submit').click();
}

/**
 * Crée un compte directement via l'API, pour les tests dont la création de compte n'est pas le sujet.
 * Passe par un client à part : le cookie du nouveau compte ne doit pas rester dans `request`,
 * sinon un second register sur ce client serait refusé (« already connected »).
 */
export async function registerFromApi(request: APIRequestContext, account: TestAccount): Promise<void> {
  const client = await newApiClient();
  try {
    const response = await client.post('/api/auth/register', {data: account, headers: await csrfHeaders(client)});
    expect(response.ok()).toBeTruthy();
  } finally {
    await client.dispose();
  }
}

/**
 * Crée un compte via l'API et retourne un client connecté à ce compte : il garde le cookie du token,
 * comme un navigateur, pour appeler directement les routes protégées sans passer par l'interface.
 * À fermer avec dispose() à la fin du test.
 */
export async function newSignedInApiClient(account: TestAccount = newTestAccount()): Promise<APIRequestContext> {
  const client = await newApiClient();
  const response = await client.post('/api/auth/register', {data: account, headers: await csrfHeaders(client)});
  expect(response.ok()).toBeTruthy();
  return client;
}

/**
 * Connecte un nouveau compte depuis l'interface : la home n'affiche les listes qu'à un utilisateur connecté.
 * Attend que le pseudo apparaisse dans le navbar, preuve que la connexion est terminée.
 */
export async function signInWithNewAccount(page: Page): Promise<TestAccount> {
  const account = newTestAccount();
  await registerFromUi(page, account);
  await expect(page.getByTestId('connected-username')).toContainText(account.username);
  return account;
}

/** Ouvre la popup d'authentification sur le formulaire de connexion. */
export async function openLoginForm(page: Page): Promise<void> {
  await openRegisterForm(page);
  await page.getByTestId('switch-to-login').click();
}

/** Remplit et envoie le formulaire de connexion, déjà ouvert. */
export async function submitLoginForm(page: Page, email: string, password: string): Promise<void> {
  await page.getByTestId('email-login-input').fill(email);
  await page.getByTestId('password-login-input').fill(password);
  await page.getByTestId('login-submit').click();
}

/**
 * Recherche `searchTerm` dans la popup ouverte, ajoute le premier résultat
 * et retourne son nom (utile pour vérifier ensuite qu'il apparaît bien où attendu).
 */
export async function addFirstSearchResult(page: Page, searchTerm: string): Promise<string> {
  await page.getByTestId('search-bar-input').fill(searchTerm);
  await page.getByTestId('search-bar-input').press('Enter');

  const firstItem = page.getByTestId('search-result').first();
  await firstItem.waitFor({state: 'visible'});
  const name = (await firstItem.getByTestId('game-item-name').textContent())?.trim() ?? '';
  await firstItem.getByTestId('game-item-add').click();

  return name;
}

/**
 * Crée une nouvelle games list depuis la home : ouvre la popup, saisit le nom,
 * ajoute le premier résultat pour chaque terme de recherche fourni, puis valide la création.
 * Retourne les noms des jeux ajoutés, dans l'ordre.
 * Un utilisateur doit déjà être connecté (voir signInWithNewAccount).
 */
export async function createGamesList(page: Page, listName: string, searchTerms: string[]): Promise<string[]> {
  await page.goto('/');
  await page.getByTestId('open-search-popup').click();
  // Même piège que dans openRegisterForm : on attend le focus de la popup avant d'écrire.
  await expect(page.getByTestId('list-name-input')).toBeFocused();
  await page.getByTestId('list-name-input').fill(listName);

  const addedNames: string[] = [];
  for (const term of searchTerms) {
    addedNames.push(await addFirstSearchResult(page, term));
  }

  // la croix (popup-close) annule : c'est le bouton de validation qui crée la liste
  await page.getByTestId('popup-confirm').click();

  return addedNames;
}

/** Locator de la carte de la dashboard portant le nom de liste donné. */
export function gamesListCard(page: Page, listName: string) {
  return page.locator('[data-testid^="games-list-card-"]')
    .filter({has: page.getByRole('heading', {name: listName})});
}

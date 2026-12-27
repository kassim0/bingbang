import {test, expect, APIRequestContext} from '@playwright/test';
import {csrfHeaders, newSignedInApiClient} from './helpers';

/**
 * Validation de la phase 2 : avec deux comptes A et B, B ne peut ni voir, ni modifier,
 * ni supprimer une liste créée par A. Les appels passent directement par l'API.
 * Depuis SEC-06, chaque compte a son propre client, qui garde son cookie de token comme un navigateur ;
 * les requêtes qui modifient quelque chose portent en plus l'en-tête CSRF.
 */

async function createList(api: APIRequestContext, name: string): Promise<number> {
  const response = await api.put('/api/game/newGamesList', {headers: await csrfHeaders(api), data: {name, games: []}});
  expect(response.ok()).toBeTruthy();
  return (await response.json()).id;
}

async function listNames(api: APIRequestContext): Promise<string[]> {
  const response = await api.get('/api/game/getGamesLists');
  expect(response.ok()).toBeTruthy();
  return (await response.json()).map((list: {name: string}) => list.name);
}

test.describe('games lists belong to their account', () => {
  let apiA: APIRequestContext;
  let apiB: APIRequestContext;
  let listName: string;
  let listId: number;

  test.beforeEach(async () => {
    apiA = await newSignedInApiClient();
    apiB = await newSignedInApiClient();
    listName = `E2E Ownership ${Date.now()}`;
    listId = await createList(apiA, listName);
  });

  test.afterEach(async () => {
    await apiA.dispose();
    await apiB.dispose();
  });

  test('B does not see the list of A', async () => {
    expect(await listNames(apiA)).toContain(listName);
    expect(await listNames(apiB)).not.toContain(listName);
  });

  test('B cannot modify the list of A (404)', async () => {
    const response = await apiB.post('/api/game/updateGamesList', {
      headers: await csrfHeaders(apiB),
      data: {gamesListId: listId, newName: 'hacked'},
    });

    expect(response.status()).toBe(404);
    expect(await listNames(apiA)).toContain(listName);
  });

  test('B cannot delete the list of A (404)', async () => {
    const response = await apiB.delete(`/api/game/deleteGamesList/${listId}`, {headers: await csrfHeaders(apiB)});

    expect(response.status()).toBe(404);
    expect(await listNames(apiA)).toContain(listName);
  });

  test('A can delete its own list', async () => {
    const response = await apiA.delete(`/api/game/deleteGamesList/${listId}`, {headers: await csrfHeaders(apiA)});

    expect(response.ok()).toBeTruthy();
    expect(await listNames(apiA)).not.toContain(listName);
  });

  test('a request without token is rejected', async ({request}) => {
    const response = await request.get('/api/game/getGamesLists');

    expect(response.status()).toBe(401);
  });

  /** SEC-06 : un autre site peut faire envoyer le cookie du token, mais pas l'en-tête CSRF. */
  test('a request with the token cookie but without the CSRF header is rejected (403)', async () => {
    const response = await apiA.put('/api/game/newGamesList', {data: {name: 'CSRF', games: []}});

    expect(response.status()).toBe(403);
    expect(await listNames(apiA)).not.toContain('CSRF');
  });
});

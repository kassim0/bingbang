import {test, expect} from '@playwright/test';
import {addFirstSearchResult, createGamesList, gamesListCard, signInWithNewAccount} from './helpers';

test('modifies a games list name and its games', async ({page}) => {
  const initialName = `E2E Modify ${Date.now()}`;
  const updatedName = `${initialName} - updated`;

  await signInWithNewAccount(page);

  const [originalGameName] = await createGamesList(page, initialName, ['mario']);

  await gamesListCard(page, initialName).click();

  // Chaque popup donne le focus à un champ à la fin de son animation : on l'attend avant d'écrire,
  // sinon il peut arriver pendant la saisie et le texte part dans le mauvais champ.
  await expect(page.getByTestId('edit-list-name-input')).toBeFocused();
  await page.getByTestId('edit-list-name-input').fill(updatedName);

  await page.getByTestId('my-list-add-game').click();
  await expect(page.getByTestId('search-bar-input')).toBeFocused();
  const addedGameName = await addFirstSearchResult(page, 'zelda');
  await page.getByTestId('popup-confirm').click();

  await page.getByRole('button', {name: `Remove ${originalGameName}`}).click();

  const [updateResponse] = await Promise.all([
    page.waitForResponse(resp => resp.url().includes('/api/game/updateGamesList') && resp.request().method() === 'POST'),
    page.getByTestId('my-list-save').click(),
  ]);
  expect(updateResponse.ok()).toBeTruthy();

  // Après la réponse, le front recharge encore les listes : fermer avant la fin ouvrirait « Discard your changes? »
  await expect(page.getByText('List saved')).toBeVisible();
  await page.getByTestId('my-list-close').click();

  const updatedCard = gamesListCard(page, updatedName);
  await expect(updatedCard).toBeVisible();
  await expect(updatedCard.getByText(originalGameName, {exact: true})).toHaveCount(0);
  await expect(updatedCard.getByText(addedGameName, {exact: true})).toBeVisible();
});

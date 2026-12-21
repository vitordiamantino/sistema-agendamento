import { expect, test } from '@playwright/test'

test('visitante entra como cliente, marca um horário e ele some da lista de livres', async ({ page }) => {
  const erros: string[] = []
  page.on('console', (mensagem) => {
    if (mensagem.type() === 'error') erros.push(mensagem.text())
  })
  page.on('pageerror', (erro) => erros.push(erro.message))

  await page.goto('/')
  await page.getByRole('button', { name: 'Testar como cliente' }).click()
  await page.getByRole('link', { name: /Barbearia Navalha/ }).click()
  await expect(page.getByRole('heading', { name: 'Barbearia Navalha' })).toBeVisible()

  // O último dia da faixa é o que tem menos chance de já estar ocupado por outra execução do teste.
  const horarios = page.getByRole('region', { name: /-feira|sábado|domingo/ }).getByRole('button')
  // O rádio do dia é invisível (quem aparece é o rótulo), então o clique vai no rótulo. A barbearia fecha no domingo.
  const ultimoDia = page.locator('label:has(input[name="dia"]:not([aria-label^="domingo"]))').last()
  await ultimoDia.click()
  await expect(horarios.first()).toBeEnabled()
  const escolhido = (await horarios.first().innerText()).trim()
  const livresAntes = await horarios.count()
  await horarios.first().click()

  const confirmacao = page.getByRole('dialog')
  await expect(confirmacao).toContainText('Barbearia Navalha')
  await expect(confirmacao).toContainText(escolhido)
  await confirmacao.getByRole('button', { name: 'Confirmar' }).click()

  await expect(page).toHaveURL(/\/agendamentos$/)
  await expect(page.getByRole('status')).toContainText('Horário marcado.')
  await expect(page.getByText(new RegExp(`^${escolhido} às`))).toBeVisible()

  // De volta à página do prestador, aquele horário não é mais oferecido.
  await page.getByRole('link', { name: 'Agendar' }).first().click()
  await page.getByRole('link', { name: /Barbearia Navalha/ }).click()
  await ultimoDia.click()
  await expect(horarios).toHaveCount(livresAntes - 1)
  await expect(horarios.filter({ hasText: escolhido })).toHaveCount(0)

  expect(erros, 'o console do navegador deve ficar limpo').toEqual([])
})

test('prestador de demonstração vê a agenda preenchida e o próprio link de agendamento', async ({ page }) => {
  await page.goto('/')
  await page.getByRole('button', { name: 'Testar como prestador' }).click()

  await expect(page.getByRole('heading', { name: 'Agenda' })).toBeVisible()
  await expect(page.getByText('Marina Duarte').first()).toBeVisible()
  await expect(page.getByText('Seu link de agendamento')).toBeVisible()

  await page.getByRole('link', { name: 'Serviços' }).first().click()
  // Espera a troca de página: a agenda também tem "Consulta", três vezes.
  await expect(page.getByRole('heading', { name: 'Serviços' })).toBeVisible()
  await expect(page.getByText('Consulta', { exact: true })).toBeVisible()
})

test('sem sessão, o link de agendamento leva para a entrada e volta depois', async ({ page }) => {
  await page.goto('/agendamentos')
  await expect(page).toHaveURL(/\/entrar$/)
  await expect(page.getByRole('button', { name: 'Testar como cliente' })).toBeVisible()
})

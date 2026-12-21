import { defineConfig, devices } from '@playwright/test'

const noCI = !!process.env.CI
const maven = process.platform === 'win32' ? '.\\mvnw.cmd' : './mvnw'

// O teste de ponta a ponta sobe a API e o front de verdade. A API precisa do Postgres: `docker compose up -d db`.
export default defineConfig({
  testDir: './e2e',
  forbidOnly: noCI,
  retries: noCI ? 1 : 0,
  reporter: noCI ? 'github' : 'list',
  use: { baseURL: 'http://localhost:5173', trace: 'retain-on-failure' },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: [
    {
      name: 'API',
      command: `${maven} -q -B spring-boot:run`,
      cwd: '../api',
      url: 'http://localhost:8080/actuator/health',
      timeout: 180_000,
      reuseExistingServer: !noCI,
    },
    {
      name: 'Front',
      command: 'npm run dev -- --port 5173 --strictPort',
      url: 'http://localhost:5173',
      reuseExistingServer: !noCI,
    },
  ],
})

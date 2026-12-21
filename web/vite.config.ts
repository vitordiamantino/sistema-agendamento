import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import type { Plugin } from 'vite'
import { defineConfig } from 'vitest/config'

// Endereço público do site: entra nas metatags do index.html (%VITE_SITE_URL%), no robots.txt e no sitemap.
// Em produção vem do painel da Vercel. É um identificador público, não um segredo.
process.env.VITE_SITE_URL ??= 'http://localhost:5173'
const site = process.env.VITE_SITE_URL.replace(/\/$/, '')

/** Só as páginas que um visitante sem conta enxerga; as telas internas pedem sessão. */
const PAGINAS_PUBLICAS = ['/entrar', '/privacidade', '/termos']

function robotsESitemap(): Plugin {
  return {
    name: 'robots-e-sitemap',
    generateBundle() {
      this.emitFile({
        type: 'asset',
        fileName: 'robots.txt',
        source: `User-agent: *\nAllow: /\nDisallow: /api/\n\nSitemap: ${site}/sitemap.xml\n`,
      })
      const urls = PAGINAS_PUBLICAS.map((pagina) => `  <url><loc>${site}${pagina}</loc></url>`).join('\n')
      this.emitFile({
        type: 'asset',
        fileName: 'sitemap.xml',
        source: `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls}\n</urlset>\n`,
      })
    },
  }
}

export default defineConfig({
  plugins: [react(), tailwindcss(), robotsESitemap()],
  server: {
    // Em desenvolvimento a API responde na mesma origem do front, como em produção (rewrite da Vercel).
    proxy: { '/api': 'http://localhost:8080' },
  },
  build: { sourcemap: false },
  // Só os testes de unidade; os de ponta a ponta (e2e/) rodam pelo Playwright.
  // Rodam em UTC+14: conta feita por engano na hora local do aparelho passaria despercebida no Brasil e em UTC.
  test: { environment: 'node', include: ['src/**/*.test.ts'], env: { TZ: 'Pacific/Kiritimati' } },
})

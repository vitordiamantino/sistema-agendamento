package com.vitordiamantino.agendamento.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

	private final RateLimitFilter filtro = new RateLimitFilter();

	private int tentar(String enderecoDaConexao, String ipNaCloudflare) throws Exception {
		return tentar("/api/auth/login", enderecoDaConexao, ipNaCloudflare);
	}

	/** Uma tentativa de login; devolve o status que o filtro deixou na resposta. */
	private int tentar(String caminho, String enderecoDaConexao, String ipNaCloudflare) throws Exception {
		MockHttpServletRequest pedido = new MockHttpServletRequest("POST", caminho);
		pedido.setRemoteAddr(enderecoDaConexao);
		if (ipNaCloudflare != null) {
			pedido.addHeader("CF-Connecting-IP", ipNaCloudflare);
		}
		MockHttpServletResponse resposta = new MockHttpServletResponse();
		filtro.doFilter(pedido, resposta, new MockFilterChain());
		return resposta.getStatus();
	}

	@Test
	void semProxyContaPeloEnderecoDaConexao() throws Exception {
		for (int i = 1; i <= RateLimitFilter.LIMITE_POR_MINUTO; i++) {
			assertThat(tentar("198.51.100.7", null)).isEqualTo(200);
		}
		assertThat(tentar("198.51.100.7", null)).isEqualTo(429);
		assertThat(tentar("198.51.100.8", null)).isEqualTo(200);
	}

	/** Em produção a conexão chega de um proxy da Cloudflare diferente a cada pedido; quem conta é o cliente. */
	@Test
	void atrasDaCloudflareContaPeloClienteENaoPeloProxy() throws Exception {
		for (int i = 1; i <= RateLimitFilter.LIMITE_POR_MINUTO; i++) {
			assertThat(tentar("172.68.0." + i, "203.0.113.9")).isEqualTo(200);
		}
		assertThat(tentar("172.68.0.99", "203.0.113.9")).isEqualTo(429);
		assertThat(tentar("172.68.0.99", "203.0.113.10")).isEqualTo(200);
	}

	/** "%6c" é a letra "l" codificada: o Spring entrega na mesma rota, então a contagem tem de ser a mesma. */
	@Test
	void caminhoCodificadoContaNaMesmaRota() throws Exception {
		for (int i = 1; i <= RateLimitFilter.LIMITE_POR_MINUTO; i++) {
			assertThat(tentar("/api/auth/login", "198.51.100.30", null)).isEqualTo(200);
		}
		assertThat(tentar("/api/auth/%6cogin", "198.51.100.30", null)).isEqualTo(429);
		assertThat(tentar("/api/auth/%64emo", "198.51.100.30", null)).isEqualTo(429);
	}
}

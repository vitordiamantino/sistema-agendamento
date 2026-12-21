package com.vitordiamantino.agendamento.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;

/**
 * Limite de tentativas nas rotas abertas (login, cadastro e demo), por IP, para frear força bruta e criação de contas
 * em massa.
 */
// ponytail: janela fixa de 1 minuto em memória, vale por instância. Com mais de uma instância, Bucket4j + Redis.
@Component
class RateLimitFilter extends OncePerRequestFilter {

	static final int LIMITE_POR_MINUTO = 20;

	private final Map<String, Integer> tentativas = new ConcurrentHashMap<>();
	private volatile long minutoAtual;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// O caminho chega cru: "/api/auth/%6cogin" é a mesma rota para o Spring, então decodifica antes de comparar.
		String rota = UriUtils.decode(request.getRequestURI(), StandardCharsets.UTF_8);
		return !"POST".equals(request.getMethod()) || !(rota.equals("/api/auth/login")
				|| rota.equals("/api/auth/cadastro") || rota.equals("/api/auth/demo"));
	}

	/**
	 * Quem está do outro lado. No Render a conexão chega de um proxy da Cloudflare, que muda a cada pedido; o IP de quem
	 * conectou vem em CF-Connecting-IP, que a Cloudflare sobrescreve se o cliente tentar mandar. Sem o cabeçalho (máquina
	 * local), vale o endereço da conexão.
	 */
	// ponytail: quem entra pelo site divide o contador do IP de saída da Vercel. Se bloquear visitante de verdade,
	// repassar o IP do visitante num cabeçalho assinado pela Vercel.
	private static String cliente(HttpServletRequest request) {
		String ip = request.getHeader("CF-Connecting-IP");
		return ip != null ? ip : request.getRemoteAddr();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long minuto = System.currentTimeMillis() / 60_000;
		if (minuto != minutoAtual) {
			tentativas.clear();
			minutoAtual = minuto;
		}
		if (tentativas.merge(cliente(request), 1, Integer::sum) > LIMITE_POR_MINUTO) {
			response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
			response.setHeader("Retry-After", "60");
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.setCharacterEncoding("UTF-8");
			response.getWriter()
				.write("{\"status\":429,\"title\":\"Too Many Requests\",\"detail\":\"Muitas tentativas. Aguarde um minuto.\"}");
			return;
		}
		chain.doFilter(request, response);
	}
}

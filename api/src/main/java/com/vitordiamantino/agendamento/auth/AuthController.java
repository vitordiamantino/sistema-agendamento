package com.vitordiamantino.agendamento.auth;

import java.nio.charset.StandardCharsets;

import com.vitordiamantino.agendamento.config.Fuso;
import com.vitordiamantino.agendamento.prestador.Prestador;
import com.vitordiamantino.agendamento.prestador.PrestadorRepository;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {

	private static final int MAXIMO_DE_DEMOS = 500;

	record Cadastro(
			@NotBlank(message = "Informe o nome") @Size(max = 80, message = "Nome com até 80 caracteres") String nome,
			@NotBlank(message = "Informe o e-mail") @Email(message = "E-mail inválido") @Size(max = 160) String email,
			// A contagem aqui é em caracteres; o limite real do BCrypt, de 72 bytes, é conferido em cadastrar().
			@NotBlank(message = "Informe a senha") @Size(min = 8, max = 72, message = "Senha de 8 a 72 caracteres") String senha,
			@NotNull(message = "Escolha o tipo de conta") Papel papel,
			// Os dois abaixo só valem para prestador.
			@Size(max = 80, message = "Até 80 caracteres") String negocio, String fuso) {
	}

	record Login(@NotBlank(message = "Informe o e-mail") String email,
			@NotBlank(message = "Informe a senha") String senha) {
	}

	record UsuarioResposta(Long id, String nome, String email, Papel papel, boolean demo) {
	}

	private final UsuarioRepository usuarios;
	private final PrestadorRepository prestadores;
	private final PasswordEncoder encoder;
	private final AuthenticationManager authenticationManager;
	private final DemoSeeder demoSeeder;
	private final SecurityContextRepository contextos = new HttpSessionSecurityContextRepository();

	AuthController(UsuarioRepository usuarios, PrestadorRepository prestadores, PasswordEncoder encoder,
			AuthenticationManager authenticationManager, DemoSeeder demoSeeder) {
		this.usuarios = usuarios;
		this.prestadores = prestadores;
		this.encoder = encoder;
		this.authenticationManager = authenticationManager;
		this.demoSeeder = demoSeeder;
	}

	@PostMapping("/cadastro")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	UsuarioResposta cadastrar(@Valid @RequestBody Cadastro dados, HttpServletRequest req, HttpServletResponse res) {
		String email = dados.email().trim().toLowerCase();
		if (usuarios.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Este e-mail já tem cadastro");
		}
		// O BCrypt só considera 72 bytes e o encoder recusa o que passa disso. Letra acentuada ocupa dois.
		if (dados.senha().getBytes(StandardCharsets.UTF_8).length > 72) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
					"Senha longa demais: letras acentuadas e símbolos ocupam mais espaço. Use uma senha menor.");
		}
		boolean prestador = dados.papel() == Papel.PRESTADOR;
		if (prestador && (dados.negocio() == null || dados.negocio().isBlank())) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Informe o nome do negócio");
		}
		Usuario novo = usuarios
			.save(new Usuario(dados.nome().trim(), email, encoder.encode(dados.senha()), dados.papel(), false));
		if (prestador) {
			prestadores.save(new Prestador(novo.getId(), dados.negocio().trim(), Fuso.de(dados.fuso()), false));
		}
		return abrirSessao(UsuarioLogado.de(novo), req, res);
	}

	@PostMapping("/login")
	UsuarioResposta entrar(@Valid @RequestBody Login dados, HttpServletRequest req, HttpServletResponse res) {
		try {
			var autenticado = authenticationManager.authenticate(UsernamePasswordAuthenticationToken
				.unauthenticated(dados.email().trim().toLowerCase(), dados.senha()));
			return abrirSessao((UsuarioLogado) autenticado.getPrincipal(), req, res);
		}
		catch (AuthenticationException e) {
			// Mesma resposta para e-mail inexistente e senha errada, para não revelar quem tem conta.
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "E-mail ou senha incorretos");
		}
	}

	@PostMapping("/demo")
	@ResponseStatus(HttpStatus.CREATED)
	UsuarioResposta entrarComoDemo(@RequestParam(defaultValue = "CLIENTE") Papel papel, HttpServletRequest req,
			HttpServletResponse res) {
		if (usuarios.countByDemoTrue() >= MAXIMO_DE_DEMOS) {
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
					"Muitas contas de demonstração abertas agora. Tente de novo mais tarde.");
		}
		return abrirSessao(UsuarioLogado.de(papel == Papel.PRESTADOR ? demoSeeder.prestador() : demoSeeder.cliente()), req, res);
	}

	/** O front chama esta rota ao abrir, para receber o cookie do token de CSRF antes do primeiro POST. */
	@GetMapping("/csrf")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void csrf(CsrfToken token) {
		token.getToken();
	}

	/** Visitante sem sessão recebe 204, e não 401: perguntar "quem sou eu" sem estar logado não é erro. */
	@GetMapping("/me")
	ResponseEntity<UsuarioResposta> eu(@AuthenticationPrincipal UsuarioLogado usuario) {
		return usuario == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(resposta(usuario));
	}

	/** Direito de exclusão (LGPD): apaga o usuário e, em cascata no banco, tudo o que é dele. */
	@DeleteMapping("/conta")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void apagarConta(@AuthenticationPrincipal UsuarioLogado usuario, HttpServletRequest req) {
		usuarios.deleteById(usuario.id());
		req.getSession().invalidate();
		SecurityContextHolder.clearContext();
	}

	private UsuarioResposta abrirSessao(UsuarioLogado usuario, HttpServletRequest req, HttpServletResponse res) {
		// Troca o id da sessão no login, para uma sessão plantada antes não continuar valendo (session fixation).
		req.getSession(true);
		req.changeSessionId();
		UsuarioLogado naSessao = usuario.semSenha();
		SecurityContext contexto = SecurityContextHolder.createEmptyContext();
		contexto.setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(naSessao, null, naSessao.getAuthorities()));
		SecurityContextHolder.setContext(contexto);
		contextos.saveContext(contexto, req, res);
		return resposta(naSessao);
	}

	private static UsuarioResposta resposta(UsuarioLogado u) {
		return new UsuarioResposta(u.id(), u.nome(), u.email(), u.papel(), u.demo());
	}
}

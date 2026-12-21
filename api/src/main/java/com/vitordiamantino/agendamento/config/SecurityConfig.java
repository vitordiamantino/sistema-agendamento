package com.vitordiamantino.agendamento.config;

import com.vitordiamantino.agendamento.auth.UsuarioRepository;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

@Configuration
@EnableScheduling
class SecurityConfig {

	@Bean
	SecurityFilterChain filtros(HttpSecurity http) throws Exception {
		http.authorizeHttpRequests(auth -> auth
			.requestMatchers("/api/auth/cadastro", "/api/auth/login", "/api/auth/demo", "/api/auth/csrf", "/api/auth/me",
					"/actuator/health")
			.permitAll()
			// O papel é conferido aqui, no servidor: esconder o menu no front não protege nada.
			.requestMatchers("/api/prestador/**")
			.hasRole("PRESTADOR")
			.requestMatchers(HttpMethod.POST, "/api/agendamentos")
			.hasRole("CLIENTE")
			.anyRequest()
			.authenticated())
			// Sessão em cookie exige proteção contra CSRF. O modo SPA entrega o token em um cookie legível pelo
			// JavaScript, que o devolve no cabeçalho X-XSRF-TOKEN a cada POST, PUT e DELETE.
			.csrf(csrf -> csrf.spa())
			// API em JSON: sem sessão responde 401, em vez de redirecionar para uma tela de login.
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.logout(logout -> logout.logoutUrl("/api/auth/logout")
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
		// Sem configuração de CORS de propósito: o front chama a API pela própria origem (proxy), então qualquer
		// outra origem fica bloqueada pelo navegador.
		return http.build();
	}

	@Bean
	UserDetailsService usuariosPorEmail(UsuarioRepository usuarios) {
		return email -> usuarios.findByEmail(email)
			.map(com.vitordiamantino.agendamento.auth.UsuarioLogado::de)
			.orElseThrow(() -> new UsernameNotFoundException(email));
	}

	@Bean
	PasswordEncoder encoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	@Bean
	AuthenticationManager authenticationManager(AuthenticationConfiguration configuracao) throws Exception {
		return configuracao.getAuthenticationManager();
	}
}

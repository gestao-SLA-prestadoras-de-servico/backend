package com.gestaosla.backend.identidade.internal;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.gestaosla.backend.shared.api.RegrasAcesso;

/**
 * API stateless autenticada pelo JWT do Keycloak (RF-01). Emissor, chaves e {@code aud} vêm do
 * application.properties; papéis e usuário inativo, do {@link UsuarioCorrenteConverter}. Endpoints restringem
 * o papel com {@code @PreAuthorize("hasRole('GESTOR')")} (RF-02).
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SegurancaConfig {

    @Bean
    @Order(1)
    SecurityFilterChain metricas(HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        // Conta de serviço não é usuário de negócio: não passa pelo UsuarioCorrenteConverter nem consulta usuario.
        JwtAuthenticationConverter conversor = new JwtAuthenticationConverter();
        conversor.setJwtGrantedAuthoritiesConverter(jwt -> {
            if (!(jwt.getClaim("resource_access") instanceof Map<?, ?> clientes)
                    || !(clientes.get("flowsla-metrics") instanceof Map<?, ?> cliente)
                    || !(cliente.get("roles") instanceof Collection<?> papeis)
                    || !papeis.contains("metrics.read")) {
                return List.of();
            }
            return List.of(new SimpleGrantedAuthority("metrics.read"));
        });
        AuthenticationEntryPoint naoAutenticado = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        AccessDeniedHandler acessoNegado = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        return http
                .securityMatcher("/actuator/prometheus")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(rotas -> rotas.anyRequest().hasAuthority("metrics.read"))
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(conversor))
                        .authenticationEntryPoint(naoAutenticado)
                        .accessDeniedHandler(acessoNegado))
                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint(naoAutenticado)
                        .accessDeniedHandler(acessoNegado))
                .build();
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http, UsuarioCorrenteConverter usuarioCorrente, List<RegrasAcesso> regrasDosModulos,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        // 401 e 403 nascem nos filtros, fora do Spring MVC: são repassados ao GlobalExceptionHandler para saírem
        // em Problem Details. O resource server tem entry point próprio (token inválido), por isso aparece duas vezes.
        AuthenticationEntryPoint naoAutenticado = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        AccessDeniedHandler acessoNegado = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        return http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Cabeçalhos de segurança gravados antes do controller: com StreamingResponseBody (download de evidência)
                // a resposta é escrita por outra thread enquanto esta ainda volta pelos filtros, e gravá-los depois
                // disputaria a mesma resposta (ConcurrentModificationException, cabeçalho perdido).
                .headers(h -> h.addObjectPostProcessor(new ObjectPostProcessor<HeaderWriterFilter>() {
                    @Override
                    public <O extends HeaderWriterFilter> O postProcess(O filtro) {
                        filtro.setShouldWriteHeadersEagerly(true);
                        return filtro;
                    }
                }))
                .authorizeHttpRequests(rotas -> {
                    rotas.requestMatchers("/actuator/health/**").permitAll();
                    // Só existem com API_DOCS_ENABLED=true (dev); desligados, dão 404.
                    rotas.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    // Papel por rota, declarado por cada módulo: 403 antes de o corpo ser lido e validado.
                    regrasDosModulos.forEach(regras -> regras.aplicar(rotas));
                    rotas.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(usuarioCorrente))
                        .authenticationEntryPoint(naoAutenticado)
                        .accessDeniedHandler(acessoNegado))
                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint(naoAutenticado)
                        .accessDeniedHandler(acessoNegado))
                .build();
    }

    // Mesmo papel dos @PreAuthorize de UsuarioController e TecnicoController. Caminho exato: /api/usuarios/me fica fora.
    @Bean
    RegrasAcesso regrasIdentidade() {
        return rotas -> rotas.requestMatchers("/api/usuarios", "/api/usuarios/*/inativacao",
                "/api/usuarios/*/chamados-a-transferir", "/api/tecnicos").hasRole("GESTOR");
    }

    // Só o frontend chama a API pelo navegador. O nome do bean é o que o .cors() procura.
    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.origem}") String origem) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(origem));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // Sem isto o navegador não lê o nome do arquivo das exportações (front e API em origens diferentes).
        config.setExposedHeaders(List.of("Content-Disposition"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}

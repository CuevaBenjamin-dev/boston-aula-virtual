package pe.boston.erp.plataforma;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.oauth2.client.JdbcOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.core.annotation.Order;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration
public class SeguridadWeb {
  private static final Pattern ID_SESION = Pattern.compile(
    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

  @Bean
  CookieSerializer cookieSesion(@Value("${BOSTON_ERP_COOKIE_MAX_AGE_SECONDS:43200}") int maxAge,
      @Value("${BOSTON_ERP_COOKIE_SECURE:false}") boolean secure) {
    var cookie = new DefaultCookieSerializer();
    cookie.setCookieName("ERP_SESSION");
    cookie.setSameSite("Lax");
    cookie.setCookieMaxAge(maxAge);
    cookie.setUseHttpOnlyCookie(true);
    cookie.setUseSecureCookie(secure);
    return new CookieSerializer() {
      @Override public List<String> readCookieValues(HttpServletRequest request) {
        try {
          return cookie.readCookieValues(request).stream()
            .filter(id -> ID_SESION.matcher(id).matches()).toList();
        } catch (IllegalArgumentException error) {
          return List.of();
        }
      }
      @Override public void writeCookieValue(CookieValue value) {
        cookie.writeCookieValue(value);
      }
    };
  }

  @Bean
  OAuth2AuthorizedClientService clientesAutorizados(JdbcTemplate jdbc, ClientRegistrationRepository registros) {
    return new JdbcOAuth2AuthorizedClientService(jdbc, registros);
  }

  @Bean
  JwtDecoder jwtDecoder(@Value("${BOSTON_JWKS_URI:http://localhost:9000/oauth2/jwks}") String jwks,
      @Value("${BOSTON_ISSUER:http://localhost:9000}") String issuer) {
    NimbusJwtDecoder decoder=NimbusJwtDecoder.withJwkSetUri(jwks).build();
    OAuth2TokenValidator<Jwt> audiencia=jwt -> jwt.getAudience().contains("api-erp")
      ?OAuth2TokenValidatorResult.success():OAuth2TokenValidatorResult.failure(
        new OAuth2Error("invalid_token","Audiencia ERP inválida",null));
    decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
      JwtValidators.createDefaultWithIssuer(issuer),audiencia));
    return decoder;
  }

  @Bean @Order(1)
  SecurityFilterChain seguridadDocumentosPropios(HttpSecurity http,PermisosAula permisos) throws Exception {
    http.securityMatcher("/api/erp/v1/integracion/documentos-propios/**")
      .authorizeHttpRequests(reglas -> reglas
        .requestMatchers(org.springframework.http.HttpMethod.GET,"/api/erp/v1/integracion/documentos-propios/laborales/**")
        .access((auth, contexto) -> new AuthorizationDecision(documentosPropios(auth.get(),"DOCENTE",permisos)))
        .requestMatchers(org.springframework.http.HttpMethod.GET, "/**")
        .access((auth, contexto) -> new AuthorizationDecision(documentosPropios(auth.get(),"ESTUDIANTE",permisos)))
        .anyRequest().denyAll())
      .oauth2ResourceServer(o -> o.jwt(org.springframework.security.config.Customizer.withDefaults()))
      .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
      .csrf(c -> c.disable());
    return http.build();
  }

  private static boolean documentosPropios(org.springframework.security.core.Authentication auth,String tipo,PermisosAula permisos) {
    return auth instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token
        && tipo.equals(token.getToken().getClaimAsString("tipo"))
        && Boolean.TRUE.equals(token.getToken().getClaim("documentos_propios"))
        && ID_SESION.matcher(java.util.Objects.toString(token.getToken().getClaim("referencia_erp"),"")).matches()
        && permisos.acceso(java.util.UUID.fromString(token.getToken().getClaimAsString("referencia_erp")),tipo)
          .modulos().contains("documentos");
  }

  @Bean @Order(1)
  SecurityFilterChain asistenciaInterna(HttpSecurity http) throws Exception {
    http.securityMatcher("/api/erp/v1/integracion/asistencia/**")
      .authorizeHttpRequests(reglas -> reglas.anyRequest().access((auth,contexto) -> {
        var a=auth.get();
        boolean valido=a instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken t
          && "aula-servicio".equals(t.getToken().getSubject())
          && t.getAuthorities().stream().anyMatch(x->"SCOPE_erp.asistencia".equals(x.getAuthority()));
        return new AuthorizationDecision(valido);
      }))
      .oauth2ResourceServer(o -> o.jwt(org.springframework.security.config.Customizer.withDefaults()))
      .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
      .csrf(c -> c.disable());
    return http.build();
  }

  @Bean @Order(1)
  SecurityFilterChain permisosAulaInternos(HttpSecurity http) throws Exception {
    http.securityMatcher("/api/erp/v1/integracion/permisos-aula/**")
      .authorizeHttpRequests(r -> r.requestMatchers(org.springframework.http.HttpMethod.GET,"/**")
        .access((auth,ctx) -> new AuthorizationDecision(auth.get() instanceof
            org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token
            && "aula-servicio".equals(token.getToken().getSubject())
            && token.getAuthorities().stream().anyMatch(a -> "SCOPE_erp.read".equals(a.getAuthority()))))
        .anyRequest().denyAll())
      .oauth2ResourceServer(o -> o.jwt(org.springframework.security.config.Customizer.withDefaults()))
      .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
      .csrf(c -> c.disable());
    return http.build();
  }

  @Bean @Order(2)
  SecurityFilterChain seguridad(HttpSecurity http, OAuth2AuthorizedClientService clientes,PermisosModulos permisos,
      @Value("${BOSTON_ERP_SESSION_ABSOLUTE_SECONDS:86400}") long duracionAbsoluta,
      @Value("${BOSTON_ERP_PUBLIC_URL:http://127.0.0.1:8089}") String publico,
      @Value("${BOSTON_ERP_AUTH_PUBLIC_URL:http://127.0.0.1:9000}") String identidad) throws Exception {
    http.authorizeHttpRequests(reglas -> reglas
        .requestMatchers("/actuator/health", "/actuator/info", "/error", "/oauth2/**",
          "/login/**", "/api/erp/v1/sesion").permitAll()
        .requestMatchers("/api/erp/v1/administracion/cuentas/**","/api/erp/v1/administracion/roles/**").access((auth, contexto) ->
          new AuthorizationDecision("ADMINISTRADOR".equals(AccesoErp.rol(auth.get()))))
        .requestMatchers("/api/erp/v1/integracion/estado","/api/erp/v1/integracion/*/reintentar").access((auth, contexto) ->
          new AuthorizationDecision(AccesoErp.gestionaErp(AccesoErp.rol(auth.get()))))
        .requestMatchers("/api/erp/v1/openapi","/api/erp/v1/openapi/**").access((auth, contexto) ->
          new AuthorizationDecision(permisos.permite(AccesoErp.rol(auth.get()),"inicio")))
        .requestMatchers("/api/erp/v1/**").access((auth, contexto) ->
          new AuthorizationDecision(permisos.permite(AccesoErp.rol(auth.get()),
            PermisosModulos.moduloHttp(contexto.getRequest().getRequestURI()))))
        .anyRequest().denyAll())
      .exceptionHandling(errores -> errores.defaultAuthenticationEntryPointFor(
        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
        solicitud -> solicitud.getRequestURI().startsWith("/api/erp/")))
      .oauth2Login(login -> login.defaultSuccessUrl(publico+"/", true))
      .logout(logout -> logout.logoutUrl("/logout")
        .addLogoutHandler((solicitud, respuesta, auth) -> {
          if (auth != null) clientes.removeAuthorizedClient("boston-erp", auth.getName());
        })
        .logoutSuccessHandler((solicitud, respuesta, auth) -> {
          String regreso = publico+"/";
          if (auth != null && auth.getPrincipal() instanceof OidcUser usuario) {
            String token = URLEncoder.encode(usuario.getIdToken().getTokenValue(), StandardCharsets.UTF_8);
            String destino = URLEncoder.encode(regreso, StandardCharsets.UTF_8);
            respuesta.sendRedirect(identidad+"/connect/logout?id_token_hint="
              + token + "&post_logout_redirect_uri=" + destino);
          } else {
            respuesta.sendRedirect(regreso);
          }
        }))
      .csrf(csrf -> csrf.spa())
      .addFilterBefore(new SesionAbsolutaFiltro(duracionAbsoluta), SecurityContextHolderFilter.class);
    return http.build();
  }
}

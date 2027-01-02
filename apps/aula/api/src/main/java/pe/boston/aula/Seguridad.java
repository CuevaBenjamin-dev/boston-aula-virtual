package pe.boston.aula;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.JdbcOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration public class Seguridad {
  private static final Pattern ID_SESION = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
  @Bean CookieSerializer cookieSesion(
      @Value("${BOSTON_COOKIE_SECURE:false}") boolean secure,
      @Value("${BOSTON_AULA_COOKIE_MAX_AGE:2147483647}") int maxAge) {
    var cookie = new DefaultCookieSerializer();
    cookie.setCookieName("AULA_SESSION");
    cookie.setSameSite("Lax");
    cookie.setCookieMaxAge(maxAge);
    cookie.setUseSecureCookie(secure);
    return new CookieSerializer() {
      @Override public List<String> readCookieValues(HttpServletRequest request) {
        try { return cookie.readCookieValues(request).stream().filter(id -> ID_SESION.matcher(id).matches()).toList(); }
        catch (IllegalArgumentException e) { return List.of(); }
      }
      @Override public void writeCookieValue(CookieValue value) { cookie.writeCookieValue(value); }
    };
  }
  @Bean OAuth2AuthorizedClientService clientesAutorizados(JdbcTemplate jdbc, ClientRegistrationRepository registros) {
    return new JdbcOAuth2AuthorizedClientService(jdbc, registros);
  }
  @Bean org.springframework.boot.web.servlet.FilterRegistrationBean<EstadoCuentaFiltro> registroEstado(EstadoCuentaFiltro filtro) {
    var registro=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filtro);
    registro.setEnabled(false); return registro;
  }
  @Bean @org.springframework.core.annotation.Order(1) SecurityFilterChain integracion(HttpSecurity http) throws Exception {
    http.securityMatcher("/api/aula/integracion/**")
      .authorizeHttpRequests(a -> a.anyRequest().hasAuthority("SCOPE_aula.proyectar"))
      .oauth2ResourceServer(o -> o.jwt(org.springframework.security.config.Customizer.withDefaults()))
      .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
      .csrf(c -> c.disable());
    return http.build();
  }
  @Bean @org.springframework.core.annotation.Order(2) SecurityFilterChain cadena(HttpSecurity http, EstadoCuentaFiltro estado, OAuth2AuthorizedClientService clientesAutorizados,
      @Value("${BOSTON_ISSUER:http://localhost:9000}") String issuer,
      @Value("${BOSTON_PUBLIC_URL:http://localhost:8088}") String publico) throws Exception {
    http.authorizeHttpRequests(a -> a
      .requestMatchers("/actuator/health", "/error", "/oauth2/**", "/login/**").permitAll()
      .requestMatchers(HttpMethod.GET, "/api/sesion", "/api/aula/perfil", "/api/aula/perfil/foto",
        "/api/aula/documentos", "/api/aula/documentos/{edicion}",
        "/api/aula/documentos/certificados", "/api/aula/documentos/certificados/{edicion}",
        "/api/aula/documentos/plan-lector", "/api/aula/documentos/plan-lector/pdf",
        "/api/aula/documentos/laborales", "/api/aula/documentos/laborales/{id}").authenticated()
      .requestMatchers(HttpMethod.POST, "/api/aula/perfil/foto", "/api/aula/cuentas/mi-clave").authenticated()
      .requestMatchers("/api/**").access((auth, contexto) -> {
        var actual=auth.get();
        boolean restringido=actual.getPrincipal() instanceof OidcUser usuario
          && ("RECURSOS_HUMANOS".equals(usuario.getClaimAsString("tipo")) ||
            (java.util.Set.of("ESTUDIANTE","DOCENTE").contains(usuario.getClaimAsString("tipo"))
              && contexto.getRequest().getAttribute(AccesoAula.ATRIBUTO)==null));
        return new AuthorizationDecision(actual.isAuthenticated()
          && !(actual instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) && !restringido);
      })
      .anyRequest().denyAll())
      .exceptionHandling(e -> e.defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), request -> request.getRequestURI().startsWith("/api/")))
      .oauth2Login(o -> o.defaultSuccessUrl(publico+"/", true).failureHandler((request,response,error) -> {
        LoggerFactory.getLogger(Seguridad.class).error("Fallo OIDC del BFF",error);
        response.sendRedirect("/login?error");
      }))
      .logout(l -> l.logoutUrl("/logout")
        .addLogoutHandler((request,response,auth) -> {
          if(auth!=null) clientesAutorizados.removeAuthorizedClient("boston",auth.getName());
        })
        .logoutSuccessHandler((request,response,auth) -> {
        if(auth!=null && auth.getPrincipal() instanceof OidcUser u) {
          String idToken=URLEncoder.encode(u.getIdToken().getTokenValue(),StandardCharsets.UTF_8);
          String regreso=URLEncoder.encode(publico+"/",StandardCharsets.UTF_8);
          response.sendRedirect(issuer+"/connect/logout?id_token_hint="+idToken+"&post_logout_redirect_uri="+regreso);
        } else response.sendRedirect(publico+"/");
      }))
      .csrf(c -> c.spa())
      .addFilterAfter(estado, org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter.class);
    return http.build();
  }
}

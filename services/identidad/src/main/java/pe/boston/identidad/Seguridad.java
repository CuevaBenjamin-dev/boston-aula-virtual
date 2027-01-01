package pe.boston.identidad;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import jakarta.servlet.http.HttpServletRequest;

@Configuration
public class Seguridad {
  private static final Pattern ID_SESION = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
  @Bean CookieSerializer cookieSesion(
      @Value("${BOSTON_COOKIE_SECURE:false}") boolean secure,
      @Value("${BOSTON_IDENTIDAD_COOKIE_MAX_AGE:2147483647}") int maxAge) {
    var cookie = new DefaultCookieSerializer();
    cookie.setCookieName("IDENTIDAD_SESSION");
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
  @Bean PasswordEncoder codificador() { return new Argon2PasswordEncoder(16, 32, 1, 19456, 2); }
  @Bean org.springframework.boot.web.servlet.FilterRegistrationBean<EstadoCuentaFiltro> registroEstado(EstadoCuentaFiltro filtro) {
    var registro=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filtro);
    registro.setEnabled(false); return registro;
  }

  @Bean UserDetailsService usuarios(JdbcTemplate jdbc) {
    return nombre -> jdbc.query("""
      SELECT usuario,clave_hash,tipo,activo,developer,bloqueo_administrativo,
        coalesce(bloqueado_hasta>now(),false) AND tipo='DOCENTE' AS espera_docente
      FROM cuentas WHERE usuario=?
      """,
      (rs, n) -> {
        boolean habilitado = rs.getBoolean("activo") && !rs.getBoolean("bloqueo_administrativo") && !rs.getBoolean("espera_docente");
        var roles = new java.util.ArrayList<SimpleGrantedAuthority>();
        roles.add(new SimpleGrantedAuthority("ROLE_" + rs.getString("tipo")));
        if (rs.getBoolean("developer")) roles.add(new SimpleGrantedAuthority("developer.acceder"));
        return new User(rs.getString("usuario"), rs.getString("clave_hash"), habilitado, true, true, true, roles);
      }, nombre).stream().findFirst().orElseThrow(() -> new org.springframework.security.core.userdetails.UsernameNotFoundException(nombre));
  }

  @Bean @Order(1) SecurityFilterChain protocolo(HttpSecurity http,EstadoCuentaFiltro estado) throws Exception {
    var configurer = new OAuth2AuthorizationServerConfigurer();
    http.securityMatcher(configurer.getEndpointsMatcher())
      .with(configurer, c -> c.oidc(Customizer.withDefaults()))
      .authorizeHttpRequests(a -> a.anyRequest().authenticated())
      .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")))
      .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()))
      .addFilterAfter(estado,org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class);
    return http.build();
  }

  @Bean @Order(2) SecurityFilterChain paginas(HttpSecurity http, JdbcTemplate jdbc,EstadoCuentaFiltro estado) throws Exception {
    var jwtConverter=new JwtAuthenticationConverter();
    jwtConverter.setJwtGrantedAuthoritiesConverter(jwt -> {
      var tipo=jwt.getClaimAsString("tipo");
      var authorities=new java.util.ArrayList<org.springframework.security.core.GrantedAuthority>();
      if(tipo!=null) authorities.add(new SimpleGrantedAuthority("ROLE_"+tipo));
      Object scopes=jwt.getClaim("scope");
      if(scopes instanceof String texto) java.util.Arrays.stream(texto.split(" ")).filter(s -> !s.isBlank()).forEach(s -> authorities.add(new SimpleGrantedAuthority("SCOPE_"+s)));
      else if(scopes instanceof java.util.Collection<?> lista) lista.forEach(s -> authorities.add(new SimpleGrantedAuthority("SCOPE_"+s)));
      return authorities;
    });
    var loginsSimultaneos=new java.util.concurrent.Semaphore(8);
    http.addFilterBefore((request,response,chain)->{
      if (!(request instanceof HttpServletRequest httpRequest) || !"POST".equals(httpRequest.getMethod())
          || !httpRequest.getRequestURI().equals(httpRequest.getContextPath()+"/login")) {
        chain.doFilter(request,response);
        return;
      }
      if (!loginsSimultaneos.tryAcquire()) {
        ((jakarta.servlet.http.HttpServletResponse)response).sendError(429,"Intenta nuevamente");
        return;
      }
      try { chain.doFilter(request,response); } finally { loginsSimultaneos.release(); }
    },org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
    http.csrf(c -> c.ignoringRequestMatchers("/api/identidad/**"))
      .authorizeHttpRequests(a -> a.requestMatchers("/actuator/health", "/error", "/login", "/restablecer", "/.well-known/**", "/api/identidad/restablecer").permitAll()
      .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/identidad/familiar/solicitudes",
          "/api/identidad/familiar/seguimiento").permitAll()
      .requestMatchers("/api/identidad/integracion/**").hasAuthority("SCOPE_identidad.provision")
      .requestMatchers("/api/identidad/estado/**").hasAuthority("SCOPE_erp.read")
      .requestMatchers("/api/identidad/docentes").hasRole("DIRECCION")
      .requestMatchers("/api/identidad/directorio", "/api/identidad/mi-clave", "/clave-inicial").authenticated()
      .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/identidad/documentos/estado").hasAnyRole("ESTUDIANTE","DOCENTE")
      .requestMatchers("/api/identidad/**").hasRole("ADMINISTRADOR")
      .anyRequest().authenticated())
      .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwtConverter)))
      .formLogin(f -> f.loginPage("/login").permitAll().failureHandler((request, response, error) -> {
        String usuario = request.getParameter("username");
        if (usuario != null && usuario.length() <= 120) {
          jdbc.update("""
            UPDATE cuentas SET
              intentos_fallidos=CASE WHEN tipo='DOCENTE' AND bloqueado_hasta<=now() THEN 1
                ELSE least(intentos_fallidos,999998)+1 END,
              bloqueado_hasta=CASE WHEN tipo<>'DOCENTE' THEN bloqueado_hasta
                WHEN bloqueado_hasta>now() THEN bloqueado_hasta
                WHEN bloqueado_hasta IS NOT NULL THEN NULL
                WHEN intentos_fallidos>=4 THEN now()+interval '5 minutes' ELSE NULL END
            WHERE usuario=?
            """,usuario);
          jdbc.update("INSERT INTO auditoria_seguridad(id,accion,detalle) VALUES (?, 'LOGIN_FALLIDO', ?)", UUID.randomUUID(), usuario);
        }
        response.sendRedirect("/login?error");
      }).successHandler((request, response, authentication) -> {
        jdbc.update("UPDATE cuentas SET intentos_fallidos=0,bloqueado_hasta=NULL WHERE usuario=?", authentication.getName());
        jdbc.update("INSERT INTO auditoria_seguridad(id,cuenta_id,accion) SELECT ?,id,'LOGIN' FROM cuentas WHERE usuario=?", UUID.randomUUID(), authentication.getName());
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT cambio_clave_obligatorio FROM cuentas WHERE usuario=?",Boolean.class,authentication.getName()))) {
          var destino=new org.springframework.security.web.savedrequest.HttpSessionRequestCache().getRequest(request,response);
          if (destino!=null && destino.getRedirectUrl().contains("/oauth2/authorize"))
            request.getSession().setAttribute("bbs.oauth.destino",destino.getRedirectUrl());
          response.sendRedirect("/clave-inicial"); return;
        }
        new org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler().onAuthenticationSuccess(request, response, authentication);
      }))
      .logout(l -> l.logoutSuccessUrl("/login?logout"))
      .addFilterAfter(estado,org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class);
    return http.build();
  }

  @Bean RegisteredClientRepository clientes(JdbcTemplate jdbc, PasswordEncoder encoder,
      @Value("${BOSTON_BFF_SECRET}") String bff, @Value("${BOSTON_ERP_SECRET}") String erp,
      @Value("${BOSTON_ERP_WEB_SECRET:cambiar-local-erp-web}") String erpWeb,
      @Value("${BOSTON_PUBLIC_URL:http://localhost:8088}") String aulaPublica,
      @Value("${BOSTON_ERP_PUBLIC_URL:http://127.0.0.1:8089}") String erpPublico,
      @Value("${BOSTON_OIDC_REFRESH_SECONDS:2147483647}") long refresco,
      @Value("${BOSTON_SYNC_OIDC_CLIENTS:false}") boolean sincronizar) {
    var repo = new JdbcRegisteredClientRepository(jdbc);
    var bffActual = repo.findByClientId("aula-bff");
    var tokensBff = TokenSettings.builder().refreshTokenTimeToLive(Duration.ofSeconds(refresco))
      .reuseRefreshTokens(false).build();
    if (bffActual == null) repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
      .clientId("aula-bff").clientSecret(encoder.encode(bff)).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
      .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
      .redirectUri(aulaPublica+"/login/oauth2/code/boston")
      .postLogoutRedirectUri(aulaPublica+"/")
      .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
      .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(false).build())
      .tokenSettings(tokensBff).build());
    else if (!tokensBff.getRefreshTokenTimeToLive().equals(bffActual.getTokenSettings().getRefreshTokenTimeToLive())
        || bffActual.getTokenSettings().isReuseRefreshTokens())
      repo.save(RegisteredClient.from(bffActual).tokenSettings(tokensBff).build());
    var aulaServicio=repo.findByClientId("aula-servicio");
    if (aulaServicio == null) repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
      .clientId("aula-servicio").clientSecret(encoder.encode(erp)).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
      .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS).scope("erp.read").scope("erp.sync").scope("erp.asistencia").build());
    else if (!aulaServicio.getScopes().contains("erp.asistencia"))
      repo.save(RegisteredClient.from(aulaServicio).scope("erp.asistencia").build());
    if (repo.findByClientId("erp-integracion") == null) repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
      .clientId("erp-integracion").clientSecret(encoder.encode(erp)).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
      .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
      .scope("identidad.provision").scope("aula.proyectar").build());
    if (repo.findByClientId("erp-web") == null) repo.save(RegisteredClient.withId(UUID.randomUUID().toString())
      .clientId("erp-web").clientSecret(encoder.encode(erpWeb)).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
      .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
      .redirectUri(erpPublico+"/login/oauth2/code/boston-erp")
      .postLogoutRedirectUri(erpPublico+"/")
      .scope(OidcScopes.OPENID).scope(OidcScopes.PROFILE)
      .clientSettings(ClientSettings.builder().requireProofKey(true).requireAuthorizationConsent(false).build())
      .build());
    if (sincronizar) {
      configurarCliente(repo,encoder,"aula-bff",bff,aulaPublica,"/login/oauth2/code/boston");
      configurarCliente(repo,encoder,"erp-web",erpWeb,erpPublico,"/login/oauth2/code/boston-erp");
      configurarCliente(repo,encoder,"aula-servicio",erp,null,null);
      configurarCliente(repo,encoder,"erp-integracion",erp,null,null);
    }
    return repo;
  }

  private static void configurarCliente(RegisteredClientRepository repo,PasswordEncoder encoder,
      String cliente,String secreto,String sitio,String callback) {
    var actual=repo.findByClientId(cliente);
    boolean secretoVigente=encoder.matches(secreto,actual.getClientSecret());
    boolean urlsVigentes=sitio==null || actual.getRedirectUris().equals(java.util.Set.of(sitio+callback))
      && actual.getPostLogoutRedirectUris().equals(java.util.Set.of(sitio+"/"));
    if (secretoVigente && urlsVigentes) return;
    var configurado=RegisteredClient.from(actual);
    if (!secretoVigente) configurado.clientSecret(encoder.encode(secreto));
    if (sitio!=null) {
      configurado.redirectUris(uris -> { uris.clear(); uris.add(sitio+callback); });
      configurado.postLogoutRedirectUris(uris -> { uris.clear(); uris.add(sitio+"/"); });
    }
    repo.save(configurado.build());
  }

  @Bean OAuth2AuthorizationService autorizaciones(JdbcTemplate jdbc, RegisteredClientRepository clientes) {
    return new JdbcOAuth2AuthorizationService(jdbc, clientes);
  }
  @Bean OAuth2AuthorizationConsentService consentimientos(JdbcTemplate jdbc, RegisteredClientRepository clientes) {
    return new JdbcOAuth2AuthorizationConsentService(jdbc, clientes);
  }
  @Bean AuthorizationServerSettings configuracionServidor(@Value("${BOSTON_ISSUER}") String issuer) {
    return AuthorizationServerSettings.builder().issuer(issuer).build();
  }
  @Bean JWKSource<SecurityContext> jwk(JdbcTemplate jdbc) throws Exception {
    var claves = jdbc.query("SELECT id,privada,publica FROM claves_firma ORDER BY creado_en LIMIT 1", (rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3)));
    String id, priv, pub;
    if (claves.isEmpty()) {
      KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA"); generador.initialize(3072);
      KeyPair kp = generador.generateKeyPair();
      id = UUID.randomUUID().toString();
      priv = Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
      pub = Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
      jdbc.update("INSERT INTO claves_firma(id,privada,publica) VALUES (?,?,?)", UUID.fromString(id), priv, pub);
    } else { id=claves.getFirst().get(0); priv=claves.getFirst().get(1); pub=claves.getFirst().get(2); }
    KeyFactory factory = KeyFactory.getInstance("RSA");
    var publica = (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(pub)));
    var privada = (RSAPrivateKey) factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(priv)));
    RSAKey rsa = new RSAKey.Builder(publica).privateKey(privada).keyID(id).build();
    return (selector, context) -> selector.select(new JWKSet(rsa));
  }
  @Bean JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwk) {
    return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwk);
  }
  @Bean OAuth2TokenCustomizer<JwtEncodingContext> claims(JdbcTemplate jdbc, PasswordEncoder encoder) {
    return context -> {
      if (AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())) {
        if ("aula-servicio".equals(context.getRegisteredClient().getClientId()))
          context.getClaims().audience(java.util.List.of("api-erp"));
        return;
      }
      String usuario = context.getPrincipal().getName();
      jdbc.query("""
        SELECT id,tipo,referencia_erp,developer,tesoreria,activo,sesion_version,
          cambio_clave_obligatorio,resguardo_siagie,clave_hash FROM cuentas WHERE usuario=?
        """, rs -> {
        if (!rs.getBoolean("activo")) throw new IllegalStateException("Cuenta suspendida");
        context.getClaims().claim("cuenta_id", rs.getString("id"));
        context.getClaims().claim("tipo", rs.getString("tipo"));
        if (rs.getString("referencia_erp") != null) context.getClaims().claim("referencia_erp", rs.getString("referencia_erp"));
        context.getClaims().claim("developer", rs.getBoolean("developer"));
        context.getClaims().claim("tesoreria", rs.getBoolean("tesoreria"));
        context.getClaims().claim("sesion_version", rs.getInt("sesion_version"));
        if (org.springframework.security.oauth2.server.authorization.OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())
            && "aula-bff".equals(context.getRegisteredClient().getClientId())
            && List.of("ESTUDIANTE","DOCENTE").contains(rs.getString("tipo")) && rs.getString("referencia_erp") != null
            && !rs.getBoolean("cambio_clave_obligatorio") && !rs.getBoolean("resguardo_siagie")
            && !encoder.matches(usuario,rs.getString("clave_hash"))) {
          // UserInfo reconstruye los claims desde el registro JDBC de la autorización.
          context.getClaims().audience(new ArrayList<>(List.of("aula-bff","api-erp")));
          context.getClaims().claim("documentos_propios",true);
        }
      }, usuario);
    };
  }
}


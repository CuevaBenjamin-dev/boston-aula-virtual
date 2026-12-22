\set ON_ERROR_STOP on
SELECT format(
  'SELECT %L, count(*), coalesce(md5(string_agg(md5(to_jsonb(t)::text), '','' ORDER BY md5(to_jsonb(t)::text))), '''') FROM %I.%I t',
  tablename, schemaname, tablename)
FROM pg_tables
WHERE schemaname = 'public'
  AND tablename NOT IN ('spring_session','spring_session_attributes','oauth2_authorization',
    'oauth2_authorized_client','claves_firma','oauth2_registered_client')
ORDER BY tablename
\gexec

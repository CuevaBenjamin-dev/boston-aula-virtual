ALTER TABLE ast_adjuntos DROP CONSTRAINT ast_adjuntos_tamano_check;
ALTER TABLE ast_adjuntos ADD CONSTRAINT ast_adjuntos_tamano_check
  CHECK (tamano>0 AND tamano<=5000000);

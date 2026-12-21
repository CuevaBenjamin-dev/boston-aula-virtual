ALTER TABLE doc_firmantes
    ADD COLUMN funcion_institucional text UNIQUE CHECK (funcion_institucional = 'DIRECCION'),
    DROP CONSTRAINT doc_firmantes_check,
    ADD CONSTRAINT doc_firmantes_origen CHECK (
        num_nonnulls(persona_id, tutor_provisional_id, nombre_pendiente, funcion_institucional) = 1
    );

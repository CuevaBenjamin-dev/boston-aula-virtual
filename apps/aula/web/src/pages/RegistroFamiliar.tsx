import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { PortadaAcceso } from "../AccesoVisual";
import "./registro-familiar.scss";

type Persona = { dni: string; nombre: string };
type Recibo = {
  comprobante: string;
  anio: number;
  repetida: boolean;
  recordatorio: boolean;
  segundos: number;
  registrosAnteriores?: string[];
};
const vacia = (): Persona => ({ dni: "", nombre: "" });
const claveComprobante = "bbs-solicitud-familiar";
const claveHistorial = "bbs-comprobantes-familiares";
const api = "/api/identidad/familiar";

function DatosPersona({
  titulo,
  datos,
  cambiar,
  codigoEstudiantil = false,
}: {
  titulo: string;
  datos: Persona;
  cambiar: (datos: Persona) => void;
  codigoEstudiantil?: boolean;
}) {
  return (
    <fieldset className="registro-campos">
      <legend>{titulo}</legend>
      <label>
        {codigoEstudiantil ? "DNI o código del estudiante" : "DNI"}
        <input
          required
          pattern={codigoEstudiantil ? "[0-9]{1,24}" : "[0-9]{8}"}
          inputMode="numeric"
          maxLength={codigoEstudiantil ? 24 : 8}
          value={datos.dni}
          onChange={(e) => cambiar({ ...datos, dni: e.target.value })}
        />
      </label>
      <label>
        Nombres y apellidos completos
        <input
          required
          minLength={3}
          maxLength={200}
          value={datos.nombre}
          onChange={(e) => cambiar({ ...datos, nombre: e.target.value })}
        />
      </label>
    </fieldset>
  );
}

function ResumenPersona({
  titulo,
  persona,
}: {
  titulo: string;
  persona: Persona;
}) {
  return (
    <div className="registro-resumen-fila">
      <dt>{titulo}</dt>
      <dd>
        <strong>{persona.nombre}</strong>
        <small>Identificador {persona.dni}</small>
      </dd>
    </div>
  );
}

export default function RegistroFamiliar() {
  const [anio, setAnio] = useState<number | null>(null);
  const [apoderado, setApoderado] = useState(vacia);
  const [estudiantes, setEstudiantes] = useState([{ id: 0, datos: vacia() }]);
  const [proximoId, setProximoId] = useState(1);
  const [resumen, setResumen] = useState(false);
  const [seccionRevision, setSeccionRevision] = useState<
    "resumen" | "clave" | null
  >("clave");
  const [clave, setClave] = useState("");
  const [confirmacion, setConfirmacion] = useState("");
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState("");
  const [recibo, setRecibo] = useState<Recibo | null>(null);
  const titulo = useRef<HTMLHeadingElement>(null);
  const primerPaso = useRef(true);
  const paso = recibo ? 3 : anio === null ? 0 : resumen ? 2 : 1;
  useEffect(() => {
    if (primerPaso.current) {
      primerPaso.current = false;
      return;
    }
    titulo.current?.focus({ preventScroll: true });
  }, [paso]);
  const token = recibo?.comprobante;
  useEffect(() => {
    if (!token) return;
    let activo = true;
    const consultar = async () => {
      try {
        const r = await fetch(api + "/seguimiento", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ comprobante: token }),
        });
        if (r.ok) {
          const actual: Recibo = await r.json();
          if (activo)
            setRecibo((previo) => ({
              ...actual,
              repetida: previo?.repetida ?? false,
              registrosAnteriores: previo?.registrosAnteriores,
            }));
        }
      } catch {
        /* La recepción confirmada permanece visible. */
      }
    };
    const reloj = window.setInterval(() => void consultar(), 15000);
    return () => {
      activo = false;
      window.clearInterval(reloj);
    };
  }, [token]);

  function revisar(e: FormEvent) {
    e.preventDefault();
    const dnis = estudiantes.map((e) => e.datos.dni);
    if (new Set(dnis).size !== dnis.length || dnis.includes(apoderado.dni)) {
      setError(
        "Cada estudiante debe tener un identificador distinto al de los demás y al del apoderado.",
      );
      return;
    }
    setError("");
    setSeccionRevision("clave");
    setResumen(true);
  }

  async function enviar(e: FormEvent) {
    e.preventDefault();
    if (enviando) return;
    if (clave.length < 5 || clave.length > 128) {
      setSeccionRevision("clave");
      setError("La contraseña debe tener entre 5 y 128 caracteres.");
      return;
    }

    if (clave !== confirmacion) {
      setSeccionRevision("clave");
      setError("Las contraseñas deben coincidir.");
      return;
    }
    setError("");
    setEnviando(true);
    try {
      const comprobantes = (sessionStorage.getItem(claveHistorial) ?? "").split(",").filter(Boolean);
      const r = await fetch(api + "/solicitudes", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          anio,
          apoderado,
          estudiantes: estudiantes.map((e) => e.datos),
          clave,
          comprobante: sessionStorage.getItem(claveComprobante),
          ...(anio === 2026 && { comprobantesAnteriores: comprobantes }),
        }),
      });
      if (!r.ok)
        throw new Error(
          r.status === 429
            ? "Hay demasiados envíos. Intenta nuevamente en un minuto."
            : r.status === 400
              ? "Revisa los identificadores y escribe los nombres y apellidos completos."
              : "No se pudo enviar. Intenta nuevamente.",
        );
      const recibido: Recibo = await r.json();
      sessionStorage.setItem(claveComprobante, recibido.comprobante);
      if (anio === 2026) sessionStorage.setItem(claveHistorial,
        [...new Set([recibido.comprobante, ...comprobantes])].slice(0, 8).join(","));
      setRecibo(recibido);
      setClave("");
      setConfirmacion("");
    } catch (error) {
      setError(error instanceof Error ? error.message : "No se pudo enviar.");
    } finally {
      setEnviando(false);
    }
  }

  const avisoError = error && (
    <p className="registro-aviso registro-error" role="alert">
      {error}
    </p>
  );

  return (
    <main className="auth-page registro-familiar">
      <PortadaAcceso registro />
      <section className="auth-entry" aria-labelledby="registro-titulo">
        <Link className="registro-volver" to="/">
          <span aria-hidden="true">←</span> Volver atrás
        </Link>
        <div className="auth-entry-inner" key={paso}>
          <p className="auth-step">Registro familiar</p>
          <h1 id="registro-titulo" ref={titulo} tabIndex={-1}>
            {recibo
              ? recibo.repetida
                ? "Solicitud ya enviada"
                : "Solicitud recibida"
              : [
                  "Registrar estudiante",
                  "Datos de la familia",
                  "Revisa tu solicitud",
                ][paso]}
            <span>.</span>
          </h1>
          {!recibo && (
            <ol className="registro-pasos" aria-label="Progreso del registro">
              {["Año", "Datos", "Revisión"].map((nombre, i) => (
                <li
                  key={nombre}
                  aria-current={paso === i ? "step" : undefined}
                  data-completo={i < paso}
                >
                  {nombre}
                </li>
              ))}
            </ol>
          )}
          {recibo ? (
            <>
              <p>
                El colegio verificará los datos antes de habilitar el acceso que
                corresponda.
              </p>
              {recibo.anio === 2026 && estudiantes.filter(({ datos }) =>
                recibo.registrosAnteriores?.includes(datos.dni)).map(({ id, datos }) => (
                <p className="registro-aviso" key={id}>
                  <strong>{datos.nombre}.</strong> Este estudiante ya cuenta con un registro de acceso anterior.
                  Si no recuerdas la contraseña o necesitas actualizarla, el colegio revisará esta nueva solicitud.
                </p>
              ))}
              {recibo.anio === 2026 &&
                (recibo.recordatorio ? (
                  <div className="registro-aviso registro-espera" role="status">
                    <strong>Recordatorio de atención</strong>
                    <p>
                      Transcurrió el plazo inicial. La espera adicional estimada
                      es de unos 3 minutos.
                    </p>
                  </div>
                ) : (
                  <div className="registro-aviso registro-tiempo">
                    <div>
                      <strong>Tiempo restante aproximado</strong>
                      <small>Plazo inicial de hasta 10 minutos</small>
                    </div>
                    <b>{Math.ceil(recibo.segundos / 60)} min</b>
                    <progress
                      aria-label="Tiempo de espera restante"
                      value={Math.min(600, recibo.segundos)}
                      max={600}
                    />
                  </div>
                ))}
              <p className="auth-entry-note">
                Cuando el colegio confirme el acceso, inicia sesión con el DNI o el código
                del estudiante.
              </p>
            </>
          ) : anio === null ? (
            <>
              <p>Selecciona el año del acceso que necesitas.</p>
              <div className="registro-familiar-opciones">
                <button type="button" onClick={() => setAnio(2026)}>
                  <strong>Estudiantes 2026</strong>
                  <span>
                    Acceso a libretas y documentos de 2026, incluso si el
                    estudiante continúa en 2027.
                  </span>
                  <small>Plazo de atención de hasta 10 minutos</small>
                  <b aria-hidden="true">→</b>
                </button>
                <button type="button" onClick={() => setAnio(2027)}>
                  <strong>Estudiantes 2027</strong>
                  <span>
                    Consulta de acceso. El acceso ordinario se entrega durante
                    la matrícula en el colegio.
                  </span>
                  <b aria-hidden="true">→</b>
                </button>
              </div>
              <p className="auth-entry-note">
                El registro es una solicitud de acceso. La matrícula se realiza
                en el colegio.
              </p>
              <section className="registro-aviso" aria-labelledby="registro-ayuda">
                <strong id="registro-ayuda">¿Necesitas ayuda con tu acceso?</strong>
                <p className="auth-entry-note">
                  Si tienes dificultades para registrarte o ingresar al Aula Virtual, comunícate con nosotros
                  por WhatsApp al <a href="https://wa.me/51923880101"><strong>923 880 101</strong></a>,
                  mediante mensaje o llamada. Te atenderemos de inmediato.
                </p>
              </section>
            </>
          ) : !resumen ? (
            <form className="registro-formulario" onSubmit={revisar}>
              <div className="registro-contexto">
                <strong>Estudiantes {anio}</strong>
                <button
                  className="registro-enlace"
                  type="button"
                  onClick={() => setAnio(null)}
                >
                  Cambiar año
                </button>
              </div>
              <DatosPersona
                titulo="Apoderado"
                datos={apoderado}
                cambiar={setApoderado}
              />
              {estudiantes.map((estudiante, i) => (
                <div className="registro-estudiante" key={estudiante.id}>
                  <DatosPersona
                    codigoEstudiantil={anio === 2026}
                    titulo={`Estudiante ${i + 1}`}
                    datos={estudiante.datos}
                    cambiar={(datos) =>
                      setEstudiantes((filas) =>
                        filas.map((f) =>
                          f.id === estudiante.id ? { ...f, datos } : f,
                        ),
                      )
                    }
                  />
                  {estudiantes.length > 1 && (
                    <button
                      className="registro-enlace registro-quitar"
                      type="button"
                      aria-label={`Quitar estudiante ${i + 1}`}
                      onClick={() =>
                        setEstudiantes((filas) =>
                          filas.filter((f) => f.id !== estudiante.id),
                        )
                      }
                    >
                      Quitar
                    </button>
                  )}
                </div>
              ))}
              {estudiantes.length < 6 && (
                <button
                  className="registro-secundario"
                  type="button"
                  onClick={() => {
                    setEstudiantes((filas) => [
                      ...filas,
                      { id: proximoId, datos: vacia() },
                    ]);
                    setProximoId((id) => id + 1);
                  }}
                >
                  <span aria-hidden="true">+</span> Agregar estudiante
                </button>
              )}
              {avisoError}
              <button className="auth-submit" type="submit">
                <span>Revisar datos</span>
                <span aria-hidden="true">→</span>
              </button>
            </form>
          ) : (
            <form className="registro-formulario" onSubmit={enviar} noValidate>
              <div className="registro-contexto">
                <strong>Estudiantes {anio}</strong>
                <button
                  className="registro-enlace"
                  type="button"
                  disabled={enviando}
                  onClick={() => {
                    setResumen(false);
                    setClave("");
                    setConfirmacion("");
                    setError("");
                  }}
                >
                  Editar datos
                </button>
              </div>
              <div className="registro-acordeon">
                <button
                  type="button"
                  className="registro-acordeon-titulo"
                  aria-expanded={seccionRevision === "resumen"}
                  aria-controls="resumen-familiar"
                  onClick={() =>
                    setSeccionRevision(
                      seccionRevision === "resumen" ? null : "resumen",
                    )
                  }
                >
                  <span>Ver resumen familiar</span>
                  <span className="registro-chevron" aria-hidden="true" />
                </button>

                <div
                  id="resumen-familiar"
                  className="registro-acordeon-contenido"
                  data-abierto={seccionRevision === "resumen"}
                  inert={seccionRevision !== "resumen"}
                >
                  <dl className="registro-resumen">
                    <ResumenPersona titulo="Apoderado" persona={apoderado} />
                    {estudiantes.map(({ id, datos }, i) => (
                      <ResumenPersona
                        key={id}
                        titulo={`Estudiante ${i + 1}`}
                        persona={datos}
                      />
                    ))}
                  </dl>
                </div>
              </div>

              <div className="registro-acordeon">
                <button
                  type="button"
                  className="registro-acordeon-titulo"
                  aria-expanded={seccionRevision === "clave"}
                  aria-controls="crear-clave"
                  onClick={() =>
                    setSeccionRevision(
                      seccionRevision === "clave" ? null : "clave",
                    )
                  }
                >
                  <span>Crear contraseña</span>
                  <span className="registro-chevron" aria-hidden="true" />
                </button>

                <div
                  id="crear-clave"
                  className="registro-acordeon-contenido"
                  data-abierto={seccionRevision === "clave"}
                  inert={seccionRevision !== "clave"}
                >
                  <fieldset
                    className="registro-campos registro-claves"
                    aria-label="Crear contraseña"
                  >
                    <p>
                      Los estudiantes habilitados usarán inicialmente la misma
                      contraseña. Cada uno podrá cambiarla en Mi cuenta.
                    </p>

                    <label>
                      <small>Mínimo 5 caracteres</small>
                      <input
                        aria-label="Contraseña"
                        type="password"
                        required
                        autoComplete="new-password"
                        minLength={5}
                        maxLength={128}
                        value={clave}
                        onChange={(e) => setClave(e.target.value)}
                      />
                    </label>

                    <label>
                      Confirmar contraseña
                      <input
                        type="password"
                        required
                        autoComplete="new-password"
                        minLength={5}
                        maxLength={128}
                        value={confirmacion}
                        onChange={(e) => setConfirmacion(e.target.value)}
                      />
                    </label>
                  </fieldset>
                </div>
              </div>
              {avisoError}
              <button className="auth-submit" type="submit" disabled={enviando}>
                <span>{enviando ? "Enviando…" : "Enviar solicitud"}</span>
                <span aria-hidden="true">→</span>
              </button>
            </form>
          )}
        </div>
        <div className="auth-entry-footer">AULA VIRTUAL BOSTON</div>
      </section>
    </main>
  );
}

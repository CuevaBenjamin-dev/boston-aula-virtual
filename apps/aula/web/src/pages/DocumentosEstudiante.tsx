import CertificadosEstudiante from './CertificadosEstudiante';
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api } from "../api";

type Libreta = {
  id: string;
  anio: number;
  nivel: "PRIMARIA" | "SECUNDARIA";
  grado: number;
  seccion: string;
  numero: number;
  publicadaEn: string;
};

export function InicioEstudiante({ nombre }: { nombre?: string }) {
  return (
    <section className="section">
      <div className="page-head">
        <div>
          <h1>
            {nombre ? `Bienvenido, ${nombre}` : "Bienvenido al Aula Virtual"}
          </h1>
        </div>
      </div>
      <div className="panel list-row">
        <div>
          <strong>Libretas escolares</strong>
          <span>
            Consulta y descarga los documentos publicados a tu nombre.
          </span>
        </div>
        <Link className="button primary" to="/documentos">
          Ver mis documentos
        </Link>
      </div>
    </section>
  );
}

function LibretasEstudiante({ usuario }: { usuario: string }) {
  const { data, isPending, isError, refetch } = useQuery({
    queryKey: ["documentos-propios", usuario],
    queryFn: () => api<Libreta[]>("/documentos", { cache: "no-store" }),
    staleTime: 0,
    gcTime: 0,
  });
  if (isPending) return <p role="status">Cargando tus documentos…</p>;
  if (isError)
    return (
      <div className="alert" role="alert">
        <p>No se pudieron consultar tus documentos.</p>
        <button className="button secondary" onClick={() => void refetch()}>
          Reintentar
        </button>
      </div>
    );
  if (!data.length)
    return <p className="empty">Todavía no tienes libretas publicadas.</p>;
  return (
    <section className="section" aria-label="Libretas publicadas">
      <div className="list">
        {data.map((libreta) => {
          const ruta = "/api/aula/documentos/" + libreta.id;
          const nivel =
            libreta.nivel === "PRIMARIA" ? "Primaria" : "Secundaria";
          return (
            <article className="documento-tarjeta" key={libreta.id}>
              <div className="documento-info">
                <span className="documento-icono" aria-hidden="true">
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.6"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  >
                    <path d="M6 2.5h8l4 4V21H6zM14 2.5v4h4M9 11h6M9 15h6" />
                  </svg>
                </span>
                <div>
                  <h2>Libreta {libreta.anio}</h2>
                  <span>
                    {nivel} · {libreta.grado}.º {libreta.seccion}
                  </span>
                  <span>
                    Edición {libreta.numero} ·{" "}
                    {new Date(libreta.publicadaEn).toLocaleDateString("es-PE")}
                  </span>
                </div>
              </div>
              <div className="documento-acciones">
                <a
                  className="button secondary"
                  href={ruta}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  Ver PDF
                </a>
                <a
                  className="button primary"
                  href={ruta + "?descargar=true"}
                  download
                >
                  Descargar PDF
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.7"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M12 3v12m-5-5 5 5 5-5M5 16v5h14v-5" />
                  </svg>
                </a>
              </div>
            </article>
          );
        })}
      </div>
    </section>
  );
}

export default function DocumentosEstudiante({ usuario }: { usuario: string }) {
  return <>
    <LibretasEstudiante usuario={usuario} />
    <CertificadosEstudiante usuario={usuario} />
  </>;
}

import { useQuery } from "@tanstack/react-query";
import { api } from "../api";

type Plan = { nivel: "PRIMARIA" | "SECUNDARIA"; grado: number };
const rutaPdf = "/api/aula/documentos/plan-lector/pdf";

export default function PlanLectorEstudiante({ usuario }: { usuario: string }) {
  const { data, isPending, isError, refetch } = useQuery({
    queryKey: ["plan-lector-propio", usuario],
    queryFn: () => api<Plan[]>("/documentos/plan-lector", { cache: "no-store" }),
    staleTime: 0,
    gcTime: 0,
  });

  if (isPending) return <p role="status">Cargando tu Plan Lector…</p>;
  if (isError)
    return (
      <div className="alert" role="alert">
        <p>No se pudo consultar tu Plan Lector.</p>
        <button className="button secondary" onClick={() => void refetch()}>
          Reintentar
        </button>
      </div>
    );

  const [plan] = data;
  if (!plan) return <p className="empty">No hay un Plan Lector disponible para tu matrícula de 2026.</p>;
  const nivel = plan.nivel === "PRIMARIA" ? "Primaria" : "Secundaria";

  return (
    <section className="section" aria-label="Plan Lector asignado">
      <div className="list">
        <article className="documento-tarjeta">
          <div className="documento-info">
            <span className="documento-icono" aria-hidden="true">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor"
                strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
                <path d="M6 2.5h8l4 4V21H6zM14 2.5v4h4M9 11h6M9 15h6" />
              </svg>
            </span>
            <div>
              <h2>Plan Lector 2027</h2>
              <span>{nivel} · {plan.grado}.º · Matrícula 2026</span>
            </div>
          </div>
          <div className="documento-acciones">
            <a className="button secondary" href={rutaPdf} target="_blank" rel="noopener noreferrer">
              Ver PDF
            </a>
            <a className="button primary" href={rutaPdf + "?descargar=true"} download>
              Descargar PDF
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor"
                strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <path d="M12 3v12m-5-5 5 5 5-5M5 16v5h14v-5" />
              </svg>
            </a>
          </div>
        </article>
      </div>
    </section>
  );
}

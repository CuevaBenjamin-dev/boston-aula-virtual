import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api } from '../api'

type DocumentoLaboral = { id: string; tipo: string; titulo: string; emision: string }
const ruta = '/documentos/laborales'

export function InicioDocente() {
  return <section className="section">
    <div className="page-head"><h1>Bienvenido al Aula Virtual</h1></div>
    <div className="panel list-row"><strong>Documentos laborales</strong>
      <Link className="button primary" to="/documentos">Ver mis documentos</Link>
    </div>
  </section>
}

export function DocumentosLaborales({ usuario }: { usuario: string }) {
  const consulta = useQuery({
    queryKey: ['documentos-laborales-propios', usuario],
    queryFn: () => api<DocumentoLaboral[]>(ruta, { cache: 'no-store' }),
    staleTime: 0,
    gcTime: 0,
  })
  if (consulta.isPending) return <p role="status">Cargando tus documentos…</p>
  if (consulta.isError) return <div className="alert" role="alert">
    <p>No se pudieron consultar tus documentos.</p>
    <button className="button secondary" onClick={() => void consulta.refetch()}>Reintentar</button>
  </div>
  if (!consulta.data.length) return <p className="empty">Todavía no tienes documentos publicados.</p>
  return <section className="section" aria-label="Documentos publicados"><div className="list">
    {consulta.data.map(documento => {
      const pdf = '/api/aula' + ruta + '/' + documento.id
      const fecha = new Intl.DateTimeFormat('es-PE', { timeZone: 'UTC' }).format(new Date(documento.emision))
      return <article className="documento-tarjeta" key={documento.id}>
        <div className="documento-info">
          <span className="documento-icono" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"
            stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
            <path d="M6 2.5h8l4 4V21H6zM14 2.5v4h4M9 11h6M9 15h6" />
          </svg></span>
          <div><h2>{documento.titulo}</h2><span>{fecha}</span></div>
        </div>
        <div className="documento-acciones">
          <a href={pdf} target="_blank" rel="noopener noreferrer" className="button secondary">Ver PDF</a>
          <a href={pdf + '?descargar=true'} download className="button primary">Descargar PDF</a>
        </div>
      </article>
    })}
  </div></section>
}

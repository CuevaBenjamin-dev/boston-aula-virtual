
import { useQuery } from '@tanstack/react-query'
import { api } from '../api'

type Certificado = { id: string; taller: string; anio: number; numero: number; publicadaEn: string }

export default function CertificadosEstudiante({ usuario }: { usuario: string }) {
  const { data, isPending, isError, refetch } = useQuery({
    queryKey: ['certificados-propios', usuario],
    queryFn: () => api<Certificado[]>('/documentos/certificados', { cache: 'no-store' }),
    staleTime: 0,
    gcTime: 0,
  })
  if (isPending) return null
  if (isError) return <div className="alert" role="alert">
    <p>No se pudieron consultar tus certificados.</p>
    <button className="button secondary" onClick={() => void refetch()}>Reintentar certificados</button>
  </div>
  if (!data.length) return null
  return <section className="section" aria-label="Certificados de talleres">
    <div className="page-head"><h2>Certificados de talleres</h2></div>
    <div className="list">
      {data.map(certificado => {
        const ruta = '/api/aula/documentos/certificados/' + certificado.id
        return <article className="documento-tarjeta" key={certificado.id}>
          <div className="documento-info">
            <span className="documento-icono" aria-hidden="true">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
                <path d="M6 2.5h8l4 4V21H6zM14 2.5v4h4M9 11h6M9 15h6" />
              </svg>
            </span>
            <div>
              <h2>{certificado.taller}</h2>
              <span>Taller · {certificado.anio} · Edición {certificado.numero}</span>
              <span>{new Date(certificado.publicadaEn).toLocaleDateString('es-PE')}</span>
            </div>
          </div>
          <div className="documento-acciones">
            <a className="button secondary" href={ruta} target="_blank" rel="noopener noreferrer">Ver PDF</a>
            <a className="button primary" href={ruta + '?descargar=true'} download>Descargar PDF</a>
          </div>
        </article>
      })}
    </div>
  </section>
}

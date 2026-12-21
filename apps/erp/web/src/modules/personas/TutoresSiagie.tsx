import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

const rutaTutores = '/documentos/siagie/tutores-provisionales'
type TutorSiagie = { id: string; nombres: string; apellidos: string }
type Tutoria = { anio: number; nivel: string; grado: number; seccion: string }
type FichaTutor = { tutor: TutorSiagie; tutorias: Tutoria[]; cuenta: string | null }

const estados: Record<string, string> = {
  CONFIRMADA: 'Alta o reutilización confirmada por Identidad',
  PENDIENTE_NO_CONECTADO: 'Pendiente en Identidad',
  PROCESANDO: 'En proceso',
  ERROR: 'Pendiente de reintento',
  INTERVENCION: 'Requiere revisión en Identidad',
}

export function FichaTutorSiagie({ sesion }: { sesion: Sesion }) {
  const { id } = useParams()
  const [ficha, setFicha] = useState<FichaTutor>()
  const [error, setError] = useState('')
  useEffect(() => {
    let vigente = true
    setFicha(undefined)
    setError('')
    void erp<FichaTutor>(rutaTutores + '/' + id, sesion)
      .then(datos => { if (vigente) setFicha(datos) })
      .catch(e => { if (vigente) setError(e instanceof Error ? e.message : String(e)) })
    return () => { vigente = false }
  }, [id, sesion])

  return <section className="per-pagina">
    <Link className="per-volver" to="/personas">← Directorio</Link>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {!ficha && !error && <p role="status">Consultando ficha provisional…</p>}
    {ficha && <>
      <div className="per-titulo"><div>
        <p className="etiqueta">TUTORÍA PROVISIONAL SIAGIE</p>
        <h2>{ficha.tutor.nombres} {ficha.tutor.apellidos}</h2>
        <p>DNI y datos de contacto pendientes de regularización.</p>
      </div></div>
      <section className="per-panel">
        <div className="per-panel-cabecera"><h3>Tutorías históricas</h3></div>
        {ficha.tutorias.map(t => <div className="per-fila" key={`${t.anio}-${t.nivel}-${t.grado}-${t.seccion}`}>
          <strong>{t.anio} · {t.nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria'} · {t.grado}.º {t.seccion}</strong>
        </div>)}
      </section>
      <section className="per-panel">
        <div className="per-panel-cabecera"><h3>Cuenta de Identidad</h3></div>
        <p className="per-texto">{ficha.cuenta ? estados[ficha.cuenta] : 'Sin solicitud de cuenta'}</p>
        {ficha.cuenta === 'CONFIRMADA' && <p className="per-texto">Las cuentas nuevas quedan en resguardo hasta la activación segura.</p>}
      </section>
    </>}
  </section>
}

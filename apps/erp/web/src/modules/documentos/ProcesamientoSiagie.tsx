import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

export type Ambito = { anio: number; nivel: string; grado: number; seccion: string }
export type SolicitudLote = {
  modoPublicacion: 'CONFIRMADA' | 'AUTOMATICA'; grupo?: Ambito; esperados?: number; correcciones: boolean
}
type Edicion = { id: string; numero: number; publicada: boolean; vigente: boolean }
type Grupo = { ambito: Ambito; esperados: number | null; recibidos: number; firmados: number; publicados: number }
type Zona = { pagina: number; estado: string; x: number; y: number; ancho: number; alto: number }
export type Avance = { posicion: number; estado: string; motivo?: string; grupo?: Ambito; edicion?: Edicion }
type Candidato = {
  tutoriaId: string; titular: string; nombrePdf: string; fecha: string
  versiones: { id: string; etiqueta: string; numero: number }[]
}
type TutoriaPendiente = {
  posiciones: number[]; ambito: Ambito; fichaId: string; provisional: boolean; firma: Candidato
}

const etiquetas: Record<string, string> = {
  EN_COLA: 'En cola', TUTOR: 'Tutor pendiente', FIRMAS: 'Firmas pendientes', CUENTAS: 'Esperando a Identidad',
  GEOMETRIA: 'Revisar posición de firmas', REVISION: 'Requiere revisión', LISTA: 'Firmada, pendiente de publicar',
  PUBLICADA: 'Publicada en privado', DUPLICADO: 'Duplicado', ERROR: 'Error de procesamiento',
}
export const estadoLibreta = (estado: string) => etiquetas[estado] ?? estado
const ambitoTexto = (a: Ambito) => [a.anio, a.nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria',
  a.grado + '.º ' + (a.seccion || '· Todas las secciones')].join(' · ')
const esperaReanudacion = (estado: string) => ['TUTOR', 'FIRMAS', 'CUENTAS', 'GEOMETRIA', 'REVISION', 'ERROR'].includes(estado)
const puedeConfirmarTutor = (sesion: Sesion) => sesion.rol === 'DIRECCION' || sesion.rol === 'COORDINACION'

export function CamposCarga({ ocupado }: { ocupado: boolean }) {
  const [organizada, setOrganizada] = useState(false)
  const [correcciones, setCorrecciones] = useState(false)
  const [modo, setModo] = useState('CONFIRMADA')
  const [nivel, setNivel] = useState('PRIMARIA')
  return <div className="doc-formulario">
    <div className="per-formulario">
      <label className="per-campo">Clasificación<select disabled={ocupado} value={organizada ? 'AMBITO' : 'LIBRE'}
        name="clasificacion" onChange={e => setOrganizada(e.target.value === 'AMBITO')}>
        <option value="LIBRE">Automática desde los PDF</option><option value="AMBITO">Por año, nivel, grado y sección</option>
      </select></label>
      <label className="per-campo">Publicación<select name="modoPublicacion" disabled={ocupado} value={modo} onChange={e => setModo(e.target.value)}>
        <option value="CONFIRMADA">Confirmar antes de publicar</option>
        {!correcciones && <option value="AUTOMATICA">Automática para libretas completas</option>}
      </select></label>
      {organizada && <>
        <label className="per-campo">Año documental<input type="number" name="anio" defaultValue={2026} min={2000} max={2100} required /></label>
        <label className="per-campo">Nivel<select name="nivel" value={nivel} onChange={e => setNivel(e.target.value)}>
          <option value="PRIMARIA">Primaria</option><option value="SECUNDARIA">Secundaria</option>
        </select></label>
        <label className="per-campo">Grado<input key={nivel} name="grado" type="number" min={1} max={nivel === 'PRIMARIA' ? 6 : 5} required /></label>
        <label className="per-campo">Sección<input name="seccion" maxLength={6} pattern="[A-Za-z0-9]{1,6}" required /></label>
        <label className="per-campo">Libretas esperadas (opcional)<input name="esperados" type="number" min={1} max={2147483647} /></label>
      </>}
    </div>
    <label><input type="checkbox" name="correcciones" checked={correcciones} disabled={ocupado}
      onChange={e => { setCorrecciones(e.target.checked); if (e.target.checked) setModo('CONFIRMADA') }} /> El lote contiene libretas corregidas</label>
  </div>
}

export function opcionesLote(formulario: HTMLFormElement): SolicitudLote {
  const d = new FormData(formulario)
  const grupo = d.get('clasificacion') === 'AMBITO' ? {
    anio: Number(d.get('anio')), nivel: String(d.get('nivel')), grado: Number(d.get('grado')),
    seccion: String(d.get('seccion')).toUpperCase(),
  } : undefined
  return {
    modoPublicacion: d.get('modoPublicacion') === 'AUTOMATICA' ? 'AUTOMATICA' : 'CONFIRMADA',
    grupo, esperados: grupo && d.get('esperados') ? Number(d.get('esperados')) : undefined,
    correcciones: d.has('correcciones'),
  }
}

export function useAvances(base: string | undefined, sesion: Sesion) {
  const [resultado, setResultado] = useState<{ base: string; avances: Avance[]; grupos: Grupo[] }>()
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    if (!base) return
    let vigente = true
    let reloj: ReturnType<typeof setTimeout>
    async function consultar(ruta: string) {
      try {
        const [avances, grupos] = await Promise.all([
          erp<Avance[]>(ruta, sesion), erp<Grupo[]>(ruta + '/grupos', sesion),
        ])
        if (vigente) { setResultado({ base: ruta, avances, grupos }); setError('') }
      } catch {
        if (vigente) setError('No se pudo actualizar el procesamiento. Se reintentará.')
      }
      if (vigente) reloj = setTimeout(() => void consultar(ruta), 3500)
    }
    void consultar(base)
    return () => { vigente = false; clearTimeout(reloj) }
  }, [base, sesion, revision])
  return { datos: resultado?.base === base ? resultado : undefined, error, recargar: () => setRevision(n => n + 1) }
}

export function useTutoriasPendientes(base: string | undefined, sesion: Sesion, avances?: Avance[]) {
  const pendientes = avances?.filter(a => ['TUTOR', 'FIRMAS'].includes(a.estado))
    .map(a => a.posicion + ':' + a.estado).join(',')
  const ruta = base && pendientes && puedeConfirmarTutor(sesion) ? base + '/tutorias-pendientes' : undefined
  const [resultado, setResultado] = useState<{ ruta: string; pendientes: string; datos: TutoriaPendiente[]; error?: string }>()
  useEffect(() => {
    if (!ruta || !pendientes) return
    let vigente = true
    const clave = { ruta, pendientes }
    erp<TutoriaPendiente[]>(ruta, sesion)
      .then(datos => { if (vigente) setResultado({ ...clave, datos }) })
      .catch(e => { if (vigente) setResultado({ ...clave, datos: [], error: String(e) }) })
    return () => { vigente = false }
  }, [ruta, pendientes, sesion])
  return ruta && resultado?.ruta === ruta && resultado.pendientes === pendientes ? resultado : { datos: [], error: '' }
}

function FormularioTutor({ base, sesion, firma, posiciones, ficha, alConfirmar }: {
  base: string; sesion: Sesion; firma: Candidato; posiciones: number[]
  ficha?: { id: string; provisional: boolean }; alConfirmar: () => void
}) {
  const [version, setVersion] = useState(firma.versiones.length === 1 ? firma.versiones[0].id : '')
  const [verImagen, setVerImagen] = useState(false)
  const [ocupado, setOcupado] = useState(false)
  const [confirmado, setConfirmado] = useState(false)
  const [error, setError] = useState('')
  async function confirmar(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const sustento = new FormData(e.currentTarget).get('sustento')
    setOcupado(true); setError('')
    try {
      await erp(base + '/' + posiciones[0] + '/tutor', sesion, 'POST', {
        tutoriaId: firma.tutoriaId, versionId: version, sustento,
      })
      setConfirmado(true); alConfirmar()
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }
  return <form className="doc-formulario" onSubmit={e => void confirmar(e)}>
    <dl className="per-datos">
      <dt>Tutor según SIAGIE</dt><dd>{firma.nombrePdf}</dd>
      <dt>Firma registrada</dt><dd>{firma.titular}</dd>
      {ficha && <><dt>Ficha vinculada a las libretas</dt>
        <dd><Link className="per-volver" to={'/personas/' + (ficha.provisional ? 'tutores-siagie/' : '') + ficha.id}>
          {ficha.provisional ? 'Ver ficha provisional' : 'Ver ficha de la persona'}</Link></dd></>}
    </dl>
    <label className="per-campo">Versión de firma<select required value={version} onChange={e => { setVersion(e.target.value); setVerImagen(false) }}>
      <option value="">Seleccionar versión</option>
      {firma.versiones.map(v => <option key={v.id} value={v.id}>{v.etiqueta} · Versión {v.numero}</option>)}
    </select></label>
    {version && <div className="per-acciones"><button type="button" aria-expanded={verImagen}
      onClick={() => setVerImagen(!verImagen)}>{verImagen ? 'Ocultar firma' : 'Ver firma privada'}</button></div>}
    {verImagen && <img className="doc-imagen-privada" alt="Firma del tutor para verificar"
      src={'/api/erp/v1/documentos/firmas/versiones/' + version + '/imagen'} />}
    <label className="per-campo">Sustento de la autorización<textarea name="sustento" maxLength={500} required /></label>
    <div className="per-acciones"><button className="boton-principal" disabled={ocupado || confirmado || !version}>
      Vincular tutor y autorizar firma
    </button></div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {confirmado && <p role="status">Firma autorizada. Se reanuda el procesamiento del ámbito.</p>}
  </form>
}

export function ResumenProceso({ base, sesion, datos, error, tutorias, errorTutorias, modo, recargar }: {
  base: string; sesion: Sesion; datos?: { avances: Avance[]; grupos: Grupo[] }; error: string; recargar: () => void
  tutorias: TutoriaPendiente[]; errorTutorias?: string; modo?: string
}) {
  const [ocupado, setOcupado] = useState(false)
  const [resultado, setResultado] = useState('')
  const [confirmar, setConfirmar] = useState(false)
  const listas = datos?.avances.filter(a => a.estado === 'LISTA' && a.edicion) ?? []
  async function reanudar() {
    setOcupado(true); setResultado('')
    try { await erp(base + '/reanudar', sesion, 'POST'); recargar() }
    catch (e) { setResultado(String(e)) }
    finally { setOcupado(false) }
  }
  async function publicarListas() {
    setOcupado(true); setResultado('')
    let publicadas = 0
    for (const a of listas) {
      try { await erp(base + '/' + a.posicion + '/publicar/' + a.edicion!.id, sesion, 'POST'); publicadas++ }
      catch { /* Se muestra el saldo del lote. El detalle permite revisar la libreta. */ }
    }
    setResultado(publicadas + ' publicadas de ' + listas.length + ' seleccionadas.')
    setOcupado(false); setConfirmar(false); recargar()
  }
  return <div className="per-ficha-grupo">
    {error && <p role="status">{error}</p>}
    {errorTutorias && <p className="per-aviso" role="alert">{errorTutorias}</p>}
    {modo === 'CONFIRMADA' && <p className="per-texto">Publicación con confirmación</p>}
    {datos?.grupos.map(g => <p className="per-texto" key={ambitoTexto(g.ambito)}>
      <strong>{ambitoTexto(g.ambito)}</strong> · {g.recibidos}{g.esperados ? ' de ' + g.esperados : ''} recibidas · {g.firmados} firmadas · {g.publicados} publicadas
    </p>)}
    {tutorias.map(t => <details className="per-ficha-grupo" key={t.firma.tutoriaId}>
      <summary>Confirmar tutoría · {ambitoTexto(t.ambito)} · {t.posiciones.length} {t.posiciones.length === 1 ? 'libreta' : 'libretas'}</summary>
      <FormularioTutor base={base} sesion={sesion} firma={t.firma} posiciones={t.posiciones}
        ficha={{ id: t.fichaId, provisional: t.provisional }} alConfirmar={recargar} />
    </details>)}
    <div className="per-acciones">
      {datos?.avances.some(a => esperaReanudacion(a.estado)) && <button type="button" disabled={ocupado}
        onClick={() => void reanudar()}>Reanudar pendientes</button>}
      {listas.length > 0 && !confirmar && <button type="button" disabled={ocupado} onClick={() => setConfirmar(true)}>
        Publicar las {listas.length} libretas listas
      </button>}
      {confirmar && <><span>¿Confirmas la publicación privada de las {listas.length} libretas firmadas?</span>
        <button type="button" disabled={ocupado} onClick={() => setConfirmar(false)}>Cancelar</button>
        <button type="button" className="boton-principal" disabled={ocupado || listas.length === 0}
          onClick={() => void publicarListas()}>Confirmar publicación del lote</button></>}
    </div>
    {resultado && <p role="status">{resultado}</p>}
  </div>
}

export function DetalleProceso({ base, sesion, avance, zonaTutor, zonaDireccion, tutoriaEnResumen, recargar }: {
  base: string; sesion: Sesion; avance: Avance; zonaTutor?: Zona; zonaDireccion?: Zona; recargar: () => void
  tutoriaEnResumen: boolean
}) {
  const [candidato, setCandidato] = useState<Candidato>()
  const [ediciones, setEdiciones] = useState<Edicion[]>([])
  const [error, setError] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [publicar, setPublicar] = useState(false)
  const [ajuste, setAjuste] = useState('')
  const [pagina, setPagina] = useState<number>()
  const ruta = base + '/' + avance.posicion
  const version = avance.edicion?.id
  useEffect(() => {
    let vigente = true
    if (!tutoriaEnResumen && ['TUTOR', 'FIRMAS'].includes(avance.estado) && puedeConfirmarTutor(sesion)) {
      erp<Candidato | undefined>(ruta + '/tutor', sesion)
        .then(datos => { if (vigente) setCandidato(datos) })
        .catch(e => { if (vigente) setError(String(e)) })
    }
    erp<Edicion[]>(ruta + '/ediciones', sesion)
      .then(datos => { if (vigente) setEdiciones(datos) })
      .catch(e => { if (vigente) setError(String(e)) })
    return () => { vigente = false }
  }, [ruta, sesion, avance.estado, version, tutoriaEnResumen])

  async function operar(url: string, datos?: unknown) {
    setOcupado(true); setError('')
    try { await erp(ruta + url, sesion, 'POST', datos); setPublicar(false); setAjuste(''); recargar() }
    catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }
  function corregir(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const d = new FormData(e.currentTarget)
    const medidas = { x: Number(d.get('x')) / 100, y: Number(d.get('y')) / 100,
      ancho: Number(d.get('ancho')) / 100, alto: Number(d.get('alto')) / 100 }
    void operar('/correccion', { [ajuste]: medidas })
  }
  const admiteAjuste = ['GEOMETRIA', 'LISTA', 'PUBLICADA'].includes(avance.estado) && zonaTutor && zonaDireccion
  return <section className="per-panel" aria-label="Procesamiento de la libreta">
    <div className="per-panel-cabecera"><h3>{estadoLibreta(avance.estado)}</h3></div>
    {avance.motivo && <p className="per-texto">{avance.motivo}</p>}
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {!tutoriaEnResumen && ['TUTOR', 'FIRMAS'].includes(avance.estado) && candidato && candidato.versiones.length > 0 &&
      <FormularioTutor base={base} sesion={sesion} firma={candidato} posiciones={[avance.posicion]} alConfirmar={recargar} />}
    {ediciones.map(v => <div className="per-fila" key={v.id}>
      <span>Versión {v.numero} · {v.vigente ? 'Publicación vigente' : v.publicada ? 'Publicación anterior' : 'Copia privada'}</span>
      <a className="per-volver" href={'/api/erp/v1' + base + '/ediciones/' + v.id + '/pdf'} target="_blank" rel="noreferrer">Ver PDF firmado</a>
    </div>)}
    {avance.estado === 'LISTA' && version && <div className="per-acciones">
      {publicar ? <>
        <span>¿Publicar de forma privada la versión {avance.edicion?.numero}?</span>
        <button type="button" onClick={() => setPublicar(false)} disabled={ocupado}>Cancelar</button>
        <button type="button" className="boton-principal" onClick={() => void operar('/publicar/' + version)}
          disabled={ocupado}>Confirmar publicación</button>
      </> : <button type="button" className="boton-principal" onClick={() => setPublicar(true)} disabled={ocupado}>Publicar libreta</button>}
    </div>}
    {admiteAjuste && <details className="per-ficha-grupo">
      <summary>Revisar y corregir posición</summary>
      <div className="per-acciones">{Array.from(new Set([zonaTutor.pagina, zonaDireccion.pagina])).map(n =>
        <button type="button" key={n} aria-pressed={pagina === n} onClick={() => setPagina(n)}>Ver página original {n}</button>)}</div>
      {pagina && <img className="doc-vista-original" alt={'Página original ' + pagina}
        src={'/api/erp/v1' + ruta + '/paginas/' + pagina} />}
      <form className="doc-formulario" onSubmit={corregir}>
        <label className="per-campo">Firma que se ajustará<select value={ajuste} required onChange={e => setAjuste(e.target.value)}>
          <option value="">Seleccionar firma</option><option value="tutor">Tutor</option><option value="direccion">Dirección</option>
        </select></label>
        <p className="per-texto">Indica los porcentajes dentro de la zona libre detectada. Una corrección validada genera otra versión privada.</p>
        <div className="per-formulario">{[['x', 'Desde la izquierda (%)', 0], ['y', 'Desde arriba (%)', 0],
          ['ancho', 'Ancho (%)', 100], ['alto', 'Alto (%)', 100]].map(([campo, nombre, valor]) =>
          <label key={campo} className="per-campo">{nombre}<input name={String(campo)} type="number" required
            min={valor === 0 ? 0 : 1} max={100} step="any" defaultValue={valor} /></label>)}</div>
        <label><input type="checkbox" required /> Verifiqué la zona en la página original</label>
        <div className="per-acciones"><button className="boton-principal" disabled={ocupado}>Validar y guardar versión</button></div>
      </form>
    </details>}
  </section>
}

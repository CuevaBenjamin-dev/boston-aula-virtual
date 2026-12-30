import { useEffect, useRef, useState, type ReactNode } from 'react'
import SeleccionManualCertificados, { ambito, nivelDe, nombreDe, seleccionManualVacia, PanelResultadosCertificados,
  type Combinacion, type Matricula, type Seccion, type Taller } from './SeleccionManualCertificados'
import plantillaExcel from './plantilla-certificados-talleres.xlsx?url'
import '../personas/directorio.css'
import '../matriculas/matriculas.css'
import { IconoInstitucional } from '../../shared/ui/IconoInstitucional'
import { erp, tokenCsrf } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

const columnasExcel = ['Nombre completo', 'Talleres']

function Tabla({ titulo, columnas, amplia, children }: {
  titulo: string; columnas: string[]; amplia?: boolean; children: ReactNode
}) {
  return <div className="per-directorio-scroll cert-scroll" role="region" aria-label={'Tabla: ' + titulo} tabIndex={0}>
    <table className={'per-directorio-tabla cert-tabla' + (amplia ? ' cert-tabla-amplia' : '')} aria-label={titulo}>
      <thead><tr>{columnas.map(columna => <th key={columna} scope="col">{columna}</th>)}</tr></thead>
      <tbody>{children}</tbody>
    </table>
  </div>
}

function Confirmar({ abierto, titulo, destructivo, cerrar, confirmar, children }: {
  abierto: boolean; titulo: string; destructivo: boolean
  cerrar: () => void; confirmar: () => void; children: ReactNode
}) {
  const ventana = useRef<HTMLDialogElement>(null)
  const cancelar = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    const dialogo = ventana.current
    if (abierto && dialogo && !dialogo.open) {
      dialogo.showModal()
      cancelar.current?.focus({ preventScroll: true })
    }
  }, [abierto])

  function terminar(accion?: () => void) {
    if (!ventana.current?.open) return
    ventana.current.close()
    cerrar()
    accion?.()
  }

  return <dialog ref={ventana} className="cert-confirmacion" aria-labelledby="cert-confirmar-titulo"
    aria-describedby="cert-confirmar-mensaje" onCancel={e => { e.preventDefault(); terminar() }}>
    <button type="button" className="cert-confirmacion-cerrar" aria-label="Cerrar" onClick={() => terminar()}>×</button>
    <h3 id="cert-confirmar-titulo">{titulo}</h3>
    <p id="cert-confirmar-mensaje">{children}</p>
    <div className="cert-confirmacion-acciones">
      <button ref={cancelar} type="button" className="per-secundario" onClick={() => terminar()}>Cancelar</button>
      <button type="button" className={'boton-principal' + (destructivo ? ' cert-confirmacion-destructiva' : '')}
        onClick={() => terminar(confirmar)}>{titulo}</button>
    </div>
  </dialog>
}

const recurso = '/documentos/certificados-talleres'
type Evidencia = { matricula: string; motivos: string[] }
type FilaImportada = {
  fila: number; nombre: string; taller: string;
  matricula: Matricula | null; candidatos: Matricula[]; tallerId: string | null; error: string | null; porRevisar: boolean; evidencias: Evidencia[]
}
type Pendiente = {
  id: string; grupo: string; fila: number; nombre: string; tallerTexto: string; candidatos: Matricula[];
  matricula?: Matricula; taller?: Taller; error?: string; porRevisar: boolean; evidencias: Evidencia[]
}
function revisarCombinacion(fila: FilaImportada, talleres: Taller[]) {
  return {
    fila: fila.fila, candidatos: fila.candidatos, porRevisar: fila.porRevisar, evidencias: fila.evidencias,
    nombre: fila.matricula ? nombreDe(fila.matricula) : fila.nombre,
    matricula: fila.matricula ?? undefined,
    tallerTexto: fila.taller, taller: talleres.find(t => t.id === fila.tallerId),
    error: fila.error ?? undefined,
  }
}

function repetidasEnRevision(entrada: Pendiente[]) {
  const conocidas = new Set<string>()
  const repetidas = new Set<string>()
  for (const p of entrada) {
    if (p.error || !p.matricula || !p.taller) continue
    const clave = p.matricula.estudiante + ':' + p.taller.id
    if (conocidas.has(clave)) repetidas.add(p.id)
    conocidas.add(clave)
  }
  return repetidas
}

type Certificado = {
  id: string; matricula: string; tallerId: string; estudiante: string; taller: string; nivel: string; grado: number; seccion: string; revision: number
  estado: 'BORRADOR' | 'EMITIDO' | 'PUBLICADO'; edicion: string | null; publicada: string | null
}
type Filtros = { taller: string; nivel: string; grado: string; seccion: string }
type Pagina = { filas: Certificado[]; total: number; pagina: number; limite: number }
type Consulta = { filtros: Filtros; numero: number }
type Creado = { certificado: Certificado | null; error: string | null; duplicado: boolean }
type Solicitud = Combinacion & { fila?: string }
const vacios: Filtros = { taller: '', nivel: '', grado: '', seccion: '' }
type Resultado = { id: string | null; error: string | null }
type Confirmacion =
  | { tipo: 'eliminar'; certificado: Certificado }
  | { tipo: 'publicar'; certificados: Certificado[]; masiva?: boolean }
  | { tipo: 'periodo'; anio: number }

const detalleError = (e: unknown) => e instanceof Error ? e.message : 'No se pudo completar la operación.'
const rutaPdf = (certificado: string, edicion: string) => '/api/erp/v1' + recurso + '/' + certificado + '/ediciones/' + edicion + '/pdf'

async function formulario<T>(ruta: string, campos: Record<string, File | string>): Promise<T> {
  const body = new FormData()
  for (const [clave, valor] of Object.entries(campos)) body.append(clave, valor)
  const respuesta = await fetch('/api/erp/v1' + recurso + ruta, {
    method: 'POST', credentials: 'same-origin', headers: { 'X-XSRF-TOKEN': tokenCsrf() }, body,
  })
  if (!respuesta.ok) {
    const error = await respuesta.json().catch(() => null) as { mensaje?: string } | null
    throw new Error(error?.mensaje ?? 'No se completó la operación (' + respuesta.status + ').')
  }
  return (respuesta.status === 204 ? undefined : await respuesta.json()) as T
}

export default function CertificadosTalleres({ sesion }: { sesion: Sesion }) {
  const [periodos, setPeriodos] = useState<number[]>([])
  const [periodo, setPeriodo] = useState(0)
  const [talleres, setTalleres] = useState<Taller[]>([])
  const [talleresConsulta, setTalleresConsulta] = useState<Pick<Taller, 'id' | 'nombre'>[]>([])
  const [secciones, setSecciones] = useState<Seccion[]>([])
  const [consulta, setConsulta] = useState<Consulta>({ filtros: vacios, numero: 1 })
  const [resultado, setResultado] = useState<{ consulta: Consulta; periodo: number; pagina?: Pagina; error?: string }>()
  const { filtros, numero } = consulta
  const hayFiltros = Object.values(filtros).some(Boolean)
  const vigente = resultado?.consulta === consulta && resultado.periodo === periodo
  const consultando = Boolean(periodo && hayFiltros && !vigente)
  const pagina = vigente ? resultado.pagina : undefined
  const errorConsulta = vigente ? resultado.error : undefined
  const [modalidad, setModalidad] = useState<'individual' | 'excel'>('individual')
  const [seleccionManual, setSeleccionManual] = useState(seleccionManualVacia)
  const [busqueda, setBusqueda] = useState('')
  const [busquedaLista, setBusquedaLista] = useState(false)
  const [candidatos, setCandidatos] = useState<Matricula[]>([])
  const [matricula, setMatricula] = useState<Matricula>()
  const [entrada, setEntrada] = useState<Pendiente[]>([])
  const [editando, setEditando] = useState('')
  const [rechazadas, setRechazadas] = useState<string[]>([])
  const ventanaRevision = useRef<HTMLDialogElement>(null)
  const filaEditada = entrada.filter(p => p.grupo === editando)
  const sugerencias = filaEditada[0]?.candidatos ?? []
  const [archivo, setArchivo] = useState<File>()
  const [lote, setLote] = useState<Certificado[]>([])
  const [enCurso, setEnCurso] = useState(false)
  const [aviso, setAviso] = useState<{ texto: string; exito: boolean }>()
  const [fallos, setFallos] = useState<string[]>([])
  const [confirmacion, setConfirmacion] = useState<Confirmacion>()
  const [confirmacionAbierta, setConfirmacionAbierta] = useState(false)
  const buscador = useRef<HTMLInputElement>(null)
  const archivoExcel = useRef<HTMLInputElement>(null)
  const publicando = useRef(false)

  useEffect(() => {
    let actual = true
    void erp<number[]>(recurso + '/periodos', sesion).then(anios => {
      if (!actual) return
      setPeriodos(anios)
      setPeriodo(anios.includes(2026) ? 2026 : (anios[0] ?? 0))
    }).catch(e => { if (actual) setFallos([detalleError(e)]) })
    return () => { actual = false }
  }, [sesion])

  useEffect(() => {
    if (!periodo) return
    let actual = true
    const anio = '?anio=' + periodo
    void Promise.all([
      erp<Taller[]>(recurso + '/talleres' + anio, sesion),
      erp<Pick<Taller, 'id' | 'nombre'>[]>(recurso + '/talleres-consulta' + anio, sesion),
      erp<Seccion[]>(recurso + '/secciones' + anio, sesion),
    ]).then(([catalogo, opciones, oferta]) => {
      if (!actual) return
      setTalleres(catalogo); setTalleresConsulta(opciones); setSecciones(oferta)
    }).catch(e => { if (actual) setFallos([detalleError(e)]) })
    return () => { actual = false }
  }, [periodo, sesion])

  useEffect(() => {
    setCandidatos([])
    const texto = busqueda.replace(/[,，]/g, ' ').trim()
    if (!editando || !periodo || texto.length < 2 || matricula) return
    let actual = true
    const timer = window.setTimeout(() => {
      void erp<Matricula[]>(recurso + '/matriculas?anio=' + periodo + '&buscar=' + encodeURIComponent(texto), sesion)
        .then(lista => { if (actual) { setCandidatos(lista); setBusquedaLista(true) } })
        .catch(e => { if (actual) { setBusquedaLista(true); setFallos([detalleError(e)]) } })
    }, 220)
    return () => { actual = false; window.clearTimeout(timer) }
  }, [busqueda, periodo, sesion, matricula, editando])

  async function operar(fn: () => Promise<void>) {
    setEnCurso(true); setAviso(undefined); setFallos([])
    try { await fn() }
    catch (error) { setFallos([detalleError(error)]) }
    finally { setEnCurso(false) }
  }

  useEffect(() => {
    if (!periodo || !hayFiltros) return
    let actual = true
    const parametros = new URLSearchParams({ anio: String(periodo), pagina: String(numero) })
    for (const [clave, valor] of Object.entries(filtros)) if (valor) parametros.set(clave, valor)
    void erp<Pagina>(recurso + '?' + parametros, sesion)
      .then(pagina => { if (actual) setResultado({ consulta, periodo, pagina }) })
      .catch(error => { if (actual) setResultado({ consulta, periodo, error: detalleError(error) }) })
    return () => { actual = false }
  }, [consulta, filtros, hayFiltros, numero, periodo, sesion])

  function actualizar() {
    setConsulta(actual => ({ ...actual }))
  }

  function cambiarFiltro<C extends keyof Filtros>(clave: C, valor: Filtros[C]) {
    setConsulta(actual => {
      const nuevos = { ...actual.filtros, [clave]: valor }
      const oferta = secciones.filter(s => !nuevos.nivel || s.nivel === nuevos.nivel)
      if (nuevos.grado && !oferta.some(s => s.grado === Number(nuevos.grado))) nuevos.grado = ''
      if (nuevos.seccion && !oferta.some(s => s.seccion === nuevos.seccion &&
          (!nuevos.grado || s.grado === Number(nuevos.grado)))) nuevos.seccion = ''
      return { filtros: nuevos, numero: 1 }
    })
  }

  function elegirMatricula(m: Matricula) {
    setMatricula(m); setBusqueda(nombreDe(m))
  }

  function limpiarEstudiante() {
    setMatricula(undefined); setBusqueda(''); setBusquedaLista(false)
  }

  function abrirCorreccion(p: Pendiente) {
    setEditando(p.grupo)
    setBusqueda('')
    setBusquedaLista(false)
    setMatricula(undefined)
    setRechazadas([])
  }

  useEffect(() => {
    const ventana = ventanaRevision.current
    if (editando && ventana && !ventana.open) {
      ventana.showModal()
      buscador.current?.focus({ preventScroll: true })
    }
  }, [editando])

  function cerrarCorreccion() {
    ventanaRevision.current?.close()
    setEditando(''); limpiarEstudiante()
  }

  async function corregirFila() {
    if (!matricula || !filaEditada.length) return
    await operar(async () => {
      const revisadas = await erp<FilaImportada[]>(recurso + '/importar/corregir', sesion, 'POST', {
        anio: periodo, fila: filaEditada[0].fila, matricula: matricula.id,
        talleres: filaEditada.map(p => p.tallerTexto),
      })
      const porId = new Map(filaEditada.map((p, i) => [p.id, revisarCombinacion(revisadas[i], talleres)]))
      setEntrada(anteriores => anteriores.map(p => ({ ...p, ...porId.get(p.id) })))
      cerrarCorreccion()
    })
  }

  async function importar() {
    if (!archivo) return
    await operar(async () => {
      const filas = await formulario<FilaImportada[]>('/importar', { archivo, anio: String(periodo) })
      const carga = crypto.randomUUID()
      const nuevas = filas.map(fila => ({
        id: crypto.randomUUID(), grupo: carga + ':' + fila.fila, ...revisarCombinacion(fila, talleres),
      }))
      setEntrada(anteriores => [...anteriores, ...nuevas]); setArchivo(undefined)
      if (archivoExcel.current) archivoExcel.current.value = ''
    })
  }

  const repetidas = repetidasEnRevision(entrada)
  const preparados = entrada.flatMap(p => !p.error && !repetidas.has(p.id) && p.matricula && p.taller
    ? [{ matricula: p.matricula, taller: p.taller, fila: p.id }] : [])

  async function crearLote(solicitudes: Solicitud[]) {
    await operar(async () => {
      const procesadas = new Set<string>()
      const erroresPorFila = new Map<string, string>()
      const certificados: Certificado[] = []
      const errores: string[] = []
      let duplicados = 0
      let fallidas = 0
      let sinConfirmar = 0
      for (let i = 0; i < solicitudes.length; i += 20) {
        const bloque = solicitudes.slice(i, i + 20)
        try {
          const respuesta = await erp<Creado[]>(recurso + '/crear-lote', sesion, 'POST', {
            anio: periodo, inscripciones: bloque.map(p => ({ matricula: p.matricula.id, taller: p.taller.id })),
          })
          respuesta.forEach((r, j) => {
            const p = bloque[j]
            if (r.certificado) {
              certificados.push(r.certificado)
              if (p.fila) procesadas.add(p.fila)
            } else {
              const mensaje = r.error ?? 'No se pudo crear el certificado.'
              if (p.fila) erroresPorFila.set(p.fila, mensaje)
              if (r.duplicado) duplicados++
              else {
                fallidas++
                errores.push(nombreDe(p.matricula) + ' · ' + p.taller.nombre + ' · ' + mensaje)
              }
            }
          })
        } catch (e) {
          sinConfirmar = solicitudes.length - i
          errores.push(detalleError(e))
          break
        }
      }
      setEntrada(anteriores => anteriores.filter(p => !procesadas.has(p.id))
        .map(p => ({ ...p, error: erroresPorFila.get(p.id) ?? p.error })))
      setLote(anteriores => [...anteriores, ...certificados])
      setFallos(errores)
      const resultado = 'Creados: ' + certificados.length + ' · Omitidos por duplicidad: ' + duplicados
        + ' · Errores: ' + fallidas + (sinConfirmar ? ' · Sin confirmar: ' + sinConfirmar : '')
      setAviso({ texto: resultado, exito: certificados.length > 0 && !fallidas && !sinConfirmar })
      actualizar()
    })
  }

  async function publicar(certificados: Certificado[]) {
    if (publicando.current) return
    publicando.current = true
    await operar(async () => {
      const publicados = new Set<string>()
      const errores: string[] = []
      for (let i = 0; i < certificados.length; i += 20) {
        const bloque = certificados.slice(i, i + 20)
        try {
          const respuesta = await erp<Resultado[]>(recurso + '/publicar-lote', sesion, 'POST',
            bloque.map(c => ({ id: c.id, edicion: c.edicion })))
          respuesta.forEach((r,j) => {
            if (r.error) errores.push(bloque[j].estudiante + ' · ' + r.error)
            else if (r.id) publicados.add(r.id)
          })
        } catch (e) { errores.push(detalleError(e)); break }
      }
      setLote(anteriores => anteriores.filter(c => !publicados.has(c.id)))
      setFallos(errores)
      setAviso({ texto: 'Certificados publicados: ' + publicados.size + '.', exito: publicados.size > 0 && !errores.length })
      actualizar()
    }).finally(() => { publicando.current = false })
  }

  async function eliminar(c: Certificado) {
    await operar(async () => {
      await erp(recurso + '/' + c.id, sesion, 'DELETE')
      setLote(anteriores => anteriores.filter(registro => registro.id !== c.id))
      setAviso({ texto: c.publicada ? 'Certificado retirado.' : 'Certificado eliminado.', exito: true })
      actualizar()
    })
  }

  function cambiarPeriodo(anio: number) {
    setPeriodo(anio); setConsulta({ filtros: vacios, numero: 1 })
    setSecciones([]); setTalleres([]); setTalleresConsulta([])
    setEntrada([]); setEditando(''); setArchivo(undefined); setLote([])
    limpiarEstudiante(); setAviso(undefined); setFallos([])
    setSeleccionManual(seleccionManualVacia)
  }

  function abrirConfirmacion(accion: Confirmacion) {
    setConfirmacion(accion)
    setConfirmacionAbierta(true)
  }

  function acciones(c: Certificado, compactas = false) {
    const edicion = c.publicada ?? c.edicion
    return <div className={'cert-acciones ' + (compactas ? 'cert-acciones-consulta' : 'cert-acciones-fila')}>
      {edicion && <a href={rutaPdf(c.id, edicion)} target="_blank" rel="noopener noreferrer">
        {compactas && <IconoInstitucional nombre="documentos" />}Ver PDF
      </a>}
      {!c.publicada && c.edicion && <button type="button" className={compactas ? 'cert-accion-publicar' : undefined}
        disabled={enCurso} onClick={() => abrirConfirmacion({ tipo: 'publicar', certificados: [c] })}>
        {compactas && <IconoInstitucional nombre="publicar" />}Publicar
      </button>}
      <button type="button" className={compactas ? 'cert-accion-eliminar' : undefined}
        disabled={enCurso} onClick={() => abrirConfirmacion({ tipo: 'eliminar', certificado: c })}>
        {compactas && <IconoInstitucional nombre="papelera" />}
        {c.publicada ? 'Retirar' : 'Eliminar'}</button>
    </div>
  }

  const coincidencias = (busqueda.trim() ? candidatos : sugerencias).filter(m => !rechazadas.includes(m.id))
  const niveles = [...new Set(secciones.map(s => s.nivel))]
  const seccionesNivel = secciones.filter(s => !filtros.nivel || s.nivel === filtros.nivel)
  const grados = [...new Set(seccionesNivel.map(s => s.grado))].sort((a,b) => a-b)
  const nombresSeccion = [...new Set(seccionesNivel.filter(s => !filtros.grado || s.grado === Number(filtros.grado)).map(s => s.seccion))].sort()
  const tituloConfirmacion = confirmacion?.tipo === 'publicar'
    ? (confirmacion.masiva ? 'Publicación masiva' : 'Publicar certificado')
    : confirmacion?.tipo === 'eliminar'
      ? (confirmacion.certificado.publicada ? 'Retirar certificado' : 'Eliminar certificado')
      : 'Cambiar periodo'

  return <section className="per-pagina cert-talleres" aria-labelledby="cert-titulo">
    <div className="per-titulo">
      <h2 id="cert-titulo">Certificados de talleres</h2>
      <label className="per-campo">Periodo académico
        <select aria-label="Periodo académico" disabled={enCurso || !periodos.length} value={periodo}
          onChange={e => entrada.length ? abrirConfirmacion({ tipo: 'periodo', anio: Number(e.target.value) }) : cambiarPeriodo(Number(e.target.value))}>
          {!periodo && <option value="0">Selecciona un periodo</option>}
          {periodos.map(anio => <option key={anio}>{anio}</option>)}
        </select>
      </label>
    </div>
    {aviso && <p className={aviso.exito ? 'per-aviso exito' : 'per-texto'} role="status">{aviso.texto}</p>}
    {fallos.length > 0 && <div className="per-aviso" role="alert">{fallos.map((f, i) => <div key={i}>{f}</div>)}</div>}
    <section className="per-panel" aria-labelledby="cert-crear">
      <div className="per-panel-cabecera"><h3 id="cert-crear">Crear certificado</h3></div>
      <div className="cert-modalidades">
        <div className="erp-opciones" role="group" aria-label="Modalidad">
          <button type="button" className={modalidad === 'individual' ? 'seleccionado' : ''} aria-pressed={modalidad === 'individual'}
            disabled={enCurso} onClick={() => setModalidad('individual')}>Selección manual</button>
          <button type="button" className={modalidad === 'excel' ? 'seleccionado' : ''} aria-pressed={modalidad === 'excel'}
            disabled={enCurso} onClick={() => setModalidad('excel')}>Importar Excel</button>
        </div>
        <p className="per-texto cert-contadores" aria-live="polite">
          <span>Estudiantes: <strong>{Object.keys(seleccionManual.estudiantes).length}</strong></span>
          <span>Talleres: <strong>{seleccionManual.talleres.length}</strong></span>
        </p>
      </div>
      <div className="cert-aparecer" hidden={modalidad !== 'individual' || Boolean(editando)}>
        <SeleccionManualCertificados key={periodo} sesion={sesion} periodo={periodo} talleres={talleres}
          secciones={secciones} ocupado={enCurso} seleccionManual={seleccionManual} cambiarSeleccion={setSeleccionManual}
          crear={combinaciones => void crearLote(combinaciones)} />
      </div>
      {editando && <dialog ref={ventanaRevision} className="cert-confirmacion cert-dialogo-revision"
        aria-labelledby="cert-revision-titulo" onCancel={e => { e.preventDefault(); if (!enCurso) cerrarCorreccion() }}>
        <form aria-label="Revisar fila de Excel" onSubmit={e => { e.preventDefault(); void corregirFila() }}>
          <button type="button" className="cert-confirmacion-cerrar" aria-label="Cerrar revisión"
            disabled={enCurso} onClick={cerrarCorreccion}>×</button>
          <h3 id="cert-revision-titulo">Revisar fila {filaEditada[0]?.fila}</h3>
          <p><strong>Nombre en Excel</strong> {filaEditada[0]?.nombre}</p>
          <p><strong>Talleres</strong> {filaEditada.map(p => p.tallerTexto).join(', ')}</p>
          <label className="per-campo cert-espacio">Buscar matrícula
            <input ref={buscador} type="search" value={busqueda} autoComplete="off"
              placeholder="Nombres, apellidos, DNI o identificador institucional" disabled={enCurso}
              onChange={e => { setBusquedaLista(false); setBusqueda(e.target.value); setMatricula(undefined) }} />
          </label>
          {!matricula && busqueda.trim().length >= 2 && !busquedaLista && <p role="status">Buscando…</p>}
          {!matricula && !coincidencias.length && (!busqueda.trim() || busquedaLista) &&
            <p>Sin candidatos en esta vista. Puedes buscar por nombre o identificador.</p>}
          {matricula
            ? <p role="status"><strong>{nombreDe(matricula)}</strong> · {ambito(matricula)} · {periodo}
                <button type="button" className="per-secundario" disabled={enCurso}
                  onClick={() => { limpiarEstudiante(); buscador.current?.focus() }}>Cambiar selección</button></p>
            : <div className="cert-coincidencias" role="group" aria-label="Matrículas candidatas">
                {coincidencias.map(m => {
                  const evidencia = filaEditada[0]?.evidencias.find(e => e.matricula === m.id)
                  return <div className="per-fila" key={m.id}>
                    <div><strong>{nombreDe(m)}</strong>
                      <small>{ambito(m)} · {periodo}{m.documento ? ' · Documento ' + m.documento : ''}</small>
                      {evidencia
                        ? <ul>{evidencia.motivos.map(motivo => <li key={motivo}>{motivo}</li>)}</ul>
                        : <small>Resultado de búsqueda manual. Verifica el nombre y la matrícula.</small>}
                    </div>
                    <div className="cert-acciones cert-acciones-consulta">
                      <button type="button" disabled={enCurso} aria-label={'Seleccionar a ' + nombreDe(m) + ', ' + ambito(m)}
                        onClick={() => elegirMatricula(m)}>Seleccionar</button>
                      <button type="button" disabled={enCurso} aria-label={'Descartar sugerencia de ' + nombreDe(m)}
                        onClick={() => setRechazadas(actual => [...actual, m.id])}>Descartar</button>
                    </div>
                  </div>
                })}
              </div>}
          {fallos.length > 0 && <p role="alert">{fallos.join(' · ')}</p>}
          <div className="cert-confirmacion-acciones">
            <button type="button" className="per-secundario" disabled={enCurso} onClick={cerrarCorreccion}>Cancelar</button>
            <button className="boton-principal" disabled={enCurso || !matricula}>Confirmar matrícula</button>
          </div>
        </form>
      </dialog>}
      {modalidad === 'excel' && <form className="cert-bloque cert-aparecer" aria-label="Importar Excel" onSubmit={e => { e.preventDefault(); void importar() }}>
        <label className="per-campo">Archivo Excel
          <input ref={archivoExcel} type="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            disabled={!periodo || enCurso} onChange={e => setArchivo(e.target.files?.[0])} />
        </label>
        <p className="per-texto">{columnasExcel.join(' · ')}. Separa los talleres con comas. Se usará el periodo académico seleccionado.</p>
        <div className="cert-acciones">
          <button className="boton-principal" disabled={!archivo || !periodo || enCurso}>Revisar Excel</button>
          <a className="per-secundario" href={plantillaExcel} download="plantilla-certificados-talleres.xlsx">Descargar plantilla Excel</a>
        </div>
      </form>}
      {modalidad === 'excel' && entrada.length > 0 && <section className="cert-espacio cert-revision-excel" aria-label="Revisión de Excel">
        <Tabla titulo="Revisión de Excel" columnas={['Estudiante', 'Taller', 'Fila', 'Revisión', 'Acciones']}>
          {entrada.map(p => <tr key={p.id}>
            <td><strong>{p.nombre || '—'}</strong>{p.matricula && <small className="per-texto">{ambito(p.matricula)}</small>}</td>
            <td>{p.tallerTexto || '—'}</td><td>Fila {p.fila}</td>
            <td>{p.porRevisar ? <><strong>Por revisar</strong>
              <small className="per-texto">{p.candidatos.length > 0
                ? (p.error?.startsWith('Coincidencia ambigua') ? 'Varias coincidencias exactas' : 'Hay sugerencias')
                : p.error?.startsWith('El estudiante no tiene') ? 'Sin matrícula elegible' : 'Busca una matrícula manualmente'}</small></>
              : p.error ?? (repetidas.has(p.id) ? 'La inscripción ya está en el listado.' : 'Lista')}</td>
            <td><div className="cert-acciones cert-acciones-consulta">
              {p.porRevisar && <button type="button" disabled={enCurso} onClick={() => abrirCorreccion(p)}
                aria-label={'Revisar fila ' + p.fila}><IconoInstitucional nombre="editar" />Revisar</button>}
              <button type="button" className="cert-accion-eliminar" disabled={enCurso}
                onClick={() => setEntrada(actual => actual.filter(f => f.id !== p.id))}>
                <IconoInstitucional nombre="papelera" />Quitar
              </button>
            </div></td>
          </tr>)}
        </Tabla>
        <button type="button" className="boton-principal cert-espacio" disabled={enCurso || !preparados.length}
          onClick={() => void crearLote(preparados)}>Crear certificados ({preparados.length})</button>
      </section>}
      {lote.length > 0 && <section className="cert-espacio cert-lote" aria-label="Certificados pendientes de publicación">
        <Tabla titulo="Certificados pendientes de publicación" columnas={['Estudiante', 'Taller', 'Acciones']}>
          {lote.map(c => <tr key={c.id}><td><strong>{c.estudiante}</strong></td><td>{c.taller}</td><td>{acciones(c)}</td></tr>)}
        </Tabla>
        <button type="button" className="boton-principal cert-espacio" disabled={enCurso}
          onClick={() => abrirConfirmacion({ tipo: 'publicar', certificados: lote, masiva: true })}>Publicación masiva ({lote.length})</button>
      </section>}
    </section>
    <section className="per-panel" aria-labelledby="cert-listado">
      <div className="per-panel-cabecera"><h3 id="cert-listado">Consultar certificados</h3>
        {hayFiltros && (pagina ?? (consultando ? resultado?.pagina : undefined)) &&
          <span>Coincidencias: {(pagina ?? resultado?.pagina)?.total}</span>}
      </div>
      <div className="per-filtros cert-filtros" role="group" aria-label="Filtros de certificados">
          <label className="per-campo">Taller
            <select aria-label="Filtrar por taller" disabled={enCurso} value={filtros.taller} onChange={e => cambiarFiltro('taller',e.target.value)}>
              <option value="">Todos</option>{talleresConsulta.map(t => <option key={t.id} value={t.id}>{t.nombre}</option>)}
            </select>
          </label>
          <label className="per-campo">Nivel
            <select aria-label="Filtrar por nivel" disabled={enCurso} value={filtros.nivel} onChange={e => cambiarFiltro('nivel',e.target.value)}>
              <option value="">Todos</option>{niveles.map(n => <option key={n} value={n}>{nivelDe(n)}</option>)}
            </select>
          </label>
          <label className="per-campo">Grado
            <select aria-label="Filtrar por grado" disabled={enCurso} value={filtros.grado} onChange={e => cambiarFiltro('grado',e.target.value)}>
              <option value="">Todos</option>{grados.map(g => <option key={g} value={g}>{g}.º</option>)}
            </select>
          </label>
          <label className="per-campo">Sección
            <select aria-label="Filtrar por sección" disabled={enCurso} value={filtros.seccion} onChange={e => cambiarFiltro('seccion',e.target.value)}>
              <option value="">Todas</option>{nombresSeccion.map(n => <option key={n}>{n}</option>)}
            </select>
          </label>
      </div>
      <PanelResultadosCertificados clave={JSON.stringify([periodo, filtros, numero, consultando, errorConsulta])} cargando={consultando}>
        {consultando ? <p className="per-texto" role="status">Consultando certificados…</p>
          : errorConsulta ? <p className="per-aviso" role="alert">{errorConsulta}</p>
          : pagina && (!pagina.total ? <p className="per-vacio">No se encontraron certificados.</p> : <>
            <Tabla titulo="Certificados encontrados" amplia columnas={['Estudiante', 'Nivel, grado y sección', 'Taller', 'Estado', 'Acciones']}>
              {pagina.filas.map(c => <tr key={c.id}>
                <td><strong>{c.estudiante}</strong></td><td>{ambito(c)}</td><td>{c.taller}</td>
                <td><span className={c.publicada ? 'per-chip' : 'per-directorio-neutro'}>{c.publicada ? 'Publicado' : 'Pendiente'}</span></td>
                <td>{acciones(c, true)}</td>
              </tr>)}
            </Tabla>
          <div className="per-directorio-pie">
            <span className="per-texto">{(pagina.pagina - 1) * pagina.limite + 1}–{(pagina.pagina - 1) * pagina.limite + pagina.filas.length} de {pagina.total}</span>
            <div className="per-paginacion">
              <button type="button" disabled={enCurso || pagina.pagina <= 1}
                onClick={() => setConsulta({ filtros, numero: pagina.pagina - 1 })}>Anterior</button>
              <button type="button" disabled={enCurso || pagina.pagina * pagina.limite >= pagina.total}
                onClick={() => setConsulta({ filtros, numero: pagina.pagina + 1 })}>Siguiente</button>
            </div>
          </div>
        </>)}
      </PanelResultadosCertificados>
    </section>
    {confirmacion && <Confirmar abierto={confirmacionAbierta} titulo={tituloConfirmacion}
      destructivo={confirmacion.tipo === 'eliminar'} cerrar={() => setConfirmacionAbierta(false)} confirmar={() => {
        if (confirmacion.tipo === 'publicar') void publicar(confirmacion.certificados)
        else if (confirmacion.tipo === 'eliminar') void eliminar(confirmacion.certificado)
        else cambiarPeriodo(confirmacion.anio)
      }}>
      {confirmacion.tipo === 'publicar' ? (confirmacion.masiva
          ? (confirmacion.certificados.length === 1
            ? 'Se publicará 1 certificado en Mis documentos de su titular.'
            : 'Se publicarán ' + confirmacion.certificados.length + ' certificados en Mis documentos de sus titulares.')
          : 'El certificado aparecerá en Mis documentos de su titular.')
        : confirmacion.tipo === 'eliminar'
          ? (confirmacion.certificado.publicada ? 'El certificado dejará de estar disponible en el Aula Virtual del estudiante.' : 'Se eliminará el certificado pendiente. Podrás volver a crearlo.')
          : 'La revisión de Excel se descartará al cambiar el periodo.'}
    </Confirmar>}
  </section>
}

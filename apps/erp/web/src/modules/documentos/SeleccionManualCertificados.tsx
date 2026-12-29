import { useEffect, useLayoutEffect, useRef, useState, type Dispatch, type ReactNode, type SetStateAction } from 'react'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

export type Taller = { id: string; nombre: string; niveles: string[] }
export type Matricula = {
  id: string; estudiante: string; nombres: string; apellidos: string; documento: string
  nivel: string; grado: number; seccion: string
}
export type Seccion = Pick<Matricula, 'nivel' | 'grado' | 'seccion'>
export type Combinacion = { matricula: Matricula; taller: Taller }
export type SeleccionManual = { estudiantes: Record<string, Matricula>; talleres: string[] }
export const seleccionManualVacia: SeleccionManual = { estudiantes: {}, talleres: [] }

type Panel = 'estudiantes' | 'talleres' | 'seleccion'
type Carga = { clave: string; filas: Matricula[]; error?: string }
type VistaManual = { clave: string; contenido: ReactNode }

const rutaMatriculas = '/documentos/certificados-talleres/matriculas'
const aulaVacia = { nivel: '', grado: '', seccion: '' }

export const nombreDe = (m: Matricula) => m.nombres + ' ' + m.apellidos
export const nivelDe = (nivel: string) => nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria'
export const ambito = (s: Seccion) => nivelDe(s.nivel) + ' · ' + s.grado + '.º ' + s.seccion

export function PanelResultadosCertificados({ clave, cargando, children }: {
  clave: string; cargando: boolean; children: ReactNode
}) {
  const contenedor = useRef<HTMLDivElement>(null)
  const medida = useRef<HTMLDivElement>(null)
  const anterior = useRef<VistaManual>(null)
  const [saliente, setSaliente] = useState<VistaManual>()
  const vista = cargando && anterior.current?.contenido ? anterior.current : { clave, contenido: children }

  useLayoutEffect(() => {
    const previa = anterior.current
    anterior.current = vista
    if (previa?.contenido && previa.clave !== vista.clave && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
      setSaliente(previa)
    }
  }, [vista])

  useLayoutEffect(() => {
    const exterior = contenedor.current
    const interior = medida.current
    if (!exterior || !interior) return
    const movimientoReducido = matchMedia('(prefers-reduced-motion: reduce)')
    const tiempo = getComputedStyle(exterior).getPropertyValue('--cert-panel-duracion').trim()
    const duracion = parseFloat(tiempo) * (tiempo.endsWith('ms') ? 1 : 1000)
    let altura = interior.getBoundingClientRect().height
    let animacion: Animation | undefined

    const observar = new ResizeObserver(() => {
      const destino = interior.getBoundingClientRect().height
      if (destino === altura) return
      // Continuar desde la altura visible si otra selección interrumpe la transición.
      const origen = animacion?.playState === 'running' ? exterior.getBoundingClientRect().height : altura
      altura = destino
      animacion?.cancel()
      if (!movimientoReducido.matches && duracion) {
        animacion = exterior.animate({ height: [origen + 'px', destino + 'px'] },
          { duration: duracion, easing: 'ease' })
      }
    })
    const ajustarMovimiento = () => {
      if (!movimientoReducido.matches) return
      animacion?.cancel()
      altura = interior.getBoundingClientRect().height
      setSaliente(undefined)
    }
    observar.observe(interior)
    movimientoReducido.addEventListener('change', ajustarMovimiento)
    return () => {
      observar.disconnect()
      movimientoReducido.removeEventListener('change', ajustarMovimiento)
      animacion?.cancel()
    }
  }, [])

  return <div ref={contenedor} className="cert-panel-seleccion-transicion" aria-busy={cargando}>
    {saliente && <div key={saliente.clave} className="cert-panel-seleccion-vista cert-panel-seleccion-salida"
      inert aria-hidden="true" onAnimationEnd={e => {
        if (e.target === e.currentTarget) setSaliente(actual => actual === saliente ? undefined : actual)
      }}>
      {saliente.contenido}
    </div>}
    <div ref={medida} inert={cargando && vista.contenido !== children}>
      {vista.contenido && <div key={vista.clave} className="cert-panel-seleccion-vista cert-panel-seleccion-entrada">
        {vista.contenido}
      </div>}
    </div>
  </div>
}

export default function SeleccionManualCertificados({
  sesion, periodo, talleres, secciones, ocupado, seleccionManual, cambiarSeleccion, crear,
}: {
  sesion: Sesion; periodo: number; talleres: Taller[]; secciones: Seccion[]; ocupado: boolean
  seleccionManual: SeleccionManual; cambiarSeleccion: Dispatch<SetStateAction<SeleccionManual>>
  crear: (combinaciones: Combinacion[]) => void
}) {
  const [panel, setPanel] = useState<Panel>('estudiantes')
  const [buscar, setBuscar] = useState('')
  const [aula, setAula] = useState(aulaVacia)
  const [carga, setCarga] = useState<Carga>()
  const verSeleccion = useRef<HTMLButtonElement>(null)
  const { estudiantes: seleccion, talleres: talleresElegidos } = seleccionManual

  const texto = buscar.trim()
  const ambitoAcademico = Boolean(aula.nivel && aula.grado)
  const parametros = new URLSearchParams({ anio: String(periodo) })
  if (aula.nivel) parametros.set('nivel', aula.nivel)
  if (ambitoAcademico) parametros.set('grado', aula.grado)
  if (aula.seccion) parametros.set('seccion', aula.seccion)
  if (texto.length >= 2) parametros.set('buscar', texto)
  const consulta = periodo && (ambitoAcademico || texto.length >= 2)
    ? (ambitoAcademico ? '/aula?' : '?') + parametros : ''

  useEffect(() => {
    if (!consulta) return
    let vigente = true
    const timer = window.setTimeout(() => {
      void erp<Matricula[]>(rutaMatriculas + consulta, sesion)
        .then(filas => { if (vigente) setCarga({ clave: consulta, filas }) })
        .catch(error => {
          if (vigente) setCarga({ clave: consulta, filas: [], error: error instanceof Error
            ? error.message : 'No se pudo consultar a los estudiantes.' })
        })
    }, 220)
    return () => { vigente = false; window.clearTimeout(timer) }
  }, [consulta, sesion])

  const estudiantes = Object.values(seleccion)
  const elegidos = talleres.filter(t => talleresElegidos.includes(t.id))
  const disponibles = talleres.filter(t => !estudiantes.length || estudiantes.some(m => t.niveles.includes(m.nivel)))
  const combinaciones = estudiantes.flatMap(matricula => elegidos
    .filter(taller => taller.niveles.includes(matricula.nivel)).map(taller => ({ matricula, taller })))
  const incompatibles = estudiantes.length * elegidos.length - combinaciones.length
  const seccionesNivel = secciones.filter(s => s.nivel === aula.nivel)
  const niveles = [...new Set(secciones.map(s => s.nivel))]
  const grados = [...new Set(seccionesNivel.map(s => s.grado))].sort((a,b) => a-b)
  const seccionesGrado = seccionesNivel.filter(s => s.grado === Number(aula.grado))
  const filas = consulta && carga?.clave === consulta ? carga.filas : []
  const error = consulta && carga?.clave === consulta ? carga.error : undefined

  function marcarEstudiantes(registros: Matricula[], marcar: boolean) {
    if (panel === 'seleccion' && !marcar) verSeleccion.current?.focus({ preventScroll: true })
    cambiarSeleccion(anterior => {
      const nueva = { ...anterior.estudiantes }
      for (const m of registros) {
        if (marcar) nueva[m.estudiante] = m
        else if (nueva[m.estudiante]?.id === m.id) delete nueva[m.estudiante]
      }
      return { ...anterior, estudiantes: nueva }
    })
  }

  function marcarTalleres(ids: string[], marcar: boolean) {
    cambiarSeleccion(anterior => ({ ...anterior, talleres: marcar
      ? [...new Set([...anterior.talleres, ...ids])]
      : anterior.talleres.filter(id => !ids.includes(id)) }))
  }

  function cambiarAula(campo: keyof typeof aulaVacia, valor: string) {
    setPanel('estudiantes')
    setAula(actual => ({
      ...actual, [campo]: valor,
      ...(campo === 'nivel' ? { grado: '', seccion: '' } : campo === 'grado' ? { seccion: '' } : {}),
    }))
  }

  const titulo = { estudiantes: ambitoAcademico ? 'Estudiantes del aula' : 'Coincidencias de búsqueda',
    talleres: 'Talleres disponibles', seleccion: 'Estudiantes seleccionados' }[panel]
  const cargando = panel === 'estudiantes' && Boolean(consulta && carga?.clave !== consulta)
  const claveVista = panel === 'seleccion' ? panel + ':' + estudiantes.map(m => m.id).join(',')
    : panel + ':' + consulta + (cargando ? ':cargando' : texto && !consulta ? ':incompleta' : '')

  function tarjetaEstudiante(m: Matricula) {
    const marcado = seleccion[m.estudiante]?.id === m.id
    return <label className={'cert-tarjeta cert-tarjeta-estudiante' + (marcado ? ' cert-tarjeta-marcada' : '')} key={m.id}>
      <input type="checkbox" checked={marcado} disabled={ocupado}
        onChange={e => marcarEstudiantes([m], e.target.checked)} />
      <span className="cert-tarjeta-texto">
        <strong>{nombreDe(m)}</strong>
        <small>{ambito(m)}{m.documento ? ' · DNI ' + m.documento : ''}</small>
      </span>
    </label>
  }

  return <form className="cert-bloque cert-manual" onSubmit={e => { e.preventDefault(); if (combinaciones.length && !ocupado) crear(combinaciones) }}>
    <div className="cert-manual-controles"
      onFocus={() => setPanel('estudiantes')} onPointerDown={() => setPanel('estudiantes')}>
      <label className="per-campo">Estudiante
        <input type="search" value={buscar} autoComplete="off" placeholder="Buscar por nombre o DNI"
          disabled={!periodo || ocupado}
          onChange={e => { setBuscar(e.target.value); setPanel('estudiantes') }} />
      </label>
      <fieldset className="cert-aula" aria-label="Selección por aula" disabled={ocupado || !periodo}>
        <div className="cert-aula-campos">
          <label className="per-campo">Nivel
            <select aria-label="Nivel del aula" value={aula.nivel} onChange={e => cambiarAula('nivel',e.target.value)}>
              <option value="">Seleccionar</option>{niveles.map(n => <option key={n} value={n}>{nivelDe(n)}</option>)}
            </select>
          </label>
          <label className="per-campo">Grado
            <select aria-label="Grado del aula" disabled={!aula.nivel} value={aula.grado} onChange={e => cambiarAula('grado',e.target.value)}>
              <option value="">Seleccionar</option>{grados.map(g => <option key={g} value={g}>{g}.º</option>)}
            </select>
          </label>
          <label className="per-campo">Sección
            <select aria-label="Sección del aula" disabled={!aula.grado} value={aula.seccion} onChange={e => cambiarAula('seccion',e.target.value)}>
              <option value="">Todas</option>{seccionesGrado.map(s => <option key={s.seccion}>{s.seccion}</option>)}
            </select>
          </label>
        </div>
      </fieldset>
    </div>
    <div className="cert-manual-acciones">
      <div className="cert-acciones">
        <button type="button" className="per-secundario" disabled={ocupado || !periodo} aria-pressed={panel === 'talleres'}
          onClick={() => setPanel('talleres')}>Elegir talleres</button>
        <button ref={verSeleccion} type="button" className="per-secundario" disabled={ocupado || !periodo} aria-pressed={panel === 'seleccion'}
          onClick={() => setPanel('seleccion')}>Ver selección ({estudiantes.length})</button>
      </div>
      <div className="cert-acciones">
        <button className="boton-principal" disabled={ocupado || !combinaciones.length}>Crear certificados</button>
        <span className="per-texto" aria-live="polite">Certificados previstos: <strong>{combinaciones.length}</strong></span>
      </div>
    </div>
    {incompatibles > 0 && <p className="per-texto cert-manual-incompatibles">Combinaciones fuera del catálogo del nivel: {incompatibles}.</p>}

    <PanelResultadosCertificados clave={claveVista} cargando={cargando}>
      {(panel !== 'estudiantes' || aula.nivel || texto) && <section className="cert-panel-seleccion" aria-label={titulo}>
        <header className="cert-panel-seleccion-cabecera">
          <h4>{titulo}</h4>
          <div className="cert-acciones">
            {panel === 'estudiantes' && filas.length > 0 && <>
              <button type="button" className="per-secundario" disabled={ocupado || filas.every(m => seleccion[m.estudiante]?.id === m.id)}
                onClick={() => marcarEstudiantes(filas,true)}>Seleccionar todos</button>
              <button type="button" className="per-secundario" disabled={ocupado || filas.every(m => seleccion[m.estudiante]?.id !== m.id)}
                onClick={() => marcarEstudiantes(filas,false)}>Deseleccionar todos</button>
            </>}
            {panel === 'talleres' && talleres.length > 0 && <>
              <button type="button" className="per-secundario" disabled={ocupado || !disponibles.some(t => !talleresElegidos.includes(t.id))}
                onClick={() => marcarTalleres(disponibles.map(t => t.id), true)}>Seleccionar todos</button>
              <button type="button" className="per-secundario" disabled={ocupado || !elegidos.length}
                onClick={() => marcarTalleres(talleresElegidos, false)}>Deseleccionar todos</button>
            </>}
            {panel === 'seleccion' && estudiantes.length > 0 && <button type="button" className="per-secundario" disabled={ocupado}
              onClick={() => marcarEstudiantes(estudiantes, false)}>Deseleccionar todos</button>}
          </div>
        </header>
        <div className="cert-panel-seleccion-cuerpo">
          {panel === 'estudiantes' && (error ? <p className="per-aviso" role="alert">{error}</p>
            : filas.length ? <div className="cert-cuadricula">{filas.map(tarjetaEstudiante)}</div>
              : <p className="per-texto" role="status">{!consulta
                ? (texto ? 'Escribe al menos dos caracteres para buscar.' : 'Selecciona el grado.')
                : carga?.clave === consulta ? 'No se encontraron estudiantes.' : 'Buscando estudiantes…'}</p>)}
          {panel === 'seleccion' && (estudiantes.length ? <div className="cert-cuadricula">{estudiantes.map(tarjetaEstudiante)}</div>
            : <p className="per-texto">Selecciona estudiantes por nombre, DNI o aula.</p>)}
          {panel === 'talleres' && (talleres.length ? <div className="cert-cuadricula">{talleres.map(t => {
            const elegido = talleresElegidos.includes(t.id)
            const disponible = disponibles.some(d => d.id === t.id)
            return <label className={'cert-tarjeta cert-tarjeta-taller' + (elegido ? ' cert-tarjeta-marcada' : '')} key={t.id}>
              <span className="cert-tarjeta-texto">
                <strong>{t.nombre}</strong>{!disponible && <small>Sin estudiantes del nivel autorizado</small>}
              </span>
              <input type="checkbox" checked={elegido} disabled={ocupado || !elegido && !disponible}
                onChange={e => marcarTalleres([t.id], e.target.checked)} />
            </label>
          })}</div> : <p className="per-texto">El periodo no tiene talleres disponibles.</p>)}
        </div>
      </section>}
    </PanelResultadosCertificados>
  </form>
}

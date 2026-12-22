import { useEffect, useRef, useState } from 'react'
import { useOutletContext } from 'react-router-dom'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import {CalendarioAsistencia} from './CalendarioAsistencia'
import './asistencia.css'

type Seccion={seccionId:string;seccion:string;fecha:string;total:number;marcados:number;confirmada:boolean;cerrada:boolean;alertaSinMarcas:boolean;progreso:string;avancePendiente:boolean}
type SeccionOferta={id:string;anio:number;nivel:string;grado:number;nombre:string}
type Alumno={personaId:string;matriculaId:string;nombre:string;marca:string|null;borrador:string|null;visible:string;justificada:boolean;origen:string|null}
type Jornada={seccionId:string;fecha:string;lectivo:boolean;version:number;confirmada:boolean;cerrada:boolean;alertaSinMarcas:boolean;alumnos:Alumno[]}
type Persona={id:string;nombres:string;apellidos:string;documento?:string}
type Justificacion={id:string;registroId:string;estudianteId:string;nombre:string;marca:string;fecha:string;estado:string;motivo:string;version:number;comentario:string|null}
type Salida={id:string;personaId:string;nombre:string;seccion:string;estado:string;motivo:string;ocurridoEn:string}
type Historial={fecha:string;seccion:string;marca:string;visible:string;origen:string;valido:boolean}
type Estadisticas={presente:number;tardanza:number;tardanzaJustificada:number;falta:number;justificada:number;pendiente:number;marcasValidas:number;diasElegibles:number;presenciaFisica:number|null;cobertura:number|null}
type Pendiente={fecha:string;seccionId:string;seccion:string;sinMarca:number;causa:string;accion:string}
type Pagina<T>={resultados:T[];total:number;pagina:number;tamano:number}
const fechaLima=()=>new Intl.DateTimeFormat('en-CA',{timeZone:'America/Lima',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date())
const clave=()=>crypto.randomUUID()
const textoMarca=(valor:string|null)=>({PRESENTE:'Presente',TARDANZA:'Tardanza',FALTA:'Falta',PENDIENTE:'Pendiente',JUSTIFICADA:'Justificada',TARDANZA_JUSTIFICADA:'Tardanza justificada'} as Record<string,string>)[valor??'PENDIENTE']??valor
const tabs=['Control diario','Historial','Justificaciones','Salidas anticipadas','Calendario','Pendientes'] as const

function BuscarPersona({sesion,seleccionar}:{sesion:Sesion;seleccionar:(persona:Persona)=>void}){
  const [q,setQ]=useState(''),[personas,setPersonas]=useState<Persona[]>([]),[error,setError]=useState('')
  useEffect(()=>{if(q.trim().length<2){setPersonas([]);return}
    const t=setTimeout(()=>void erp<{resultados:Persona[]}>(`/personas?buscar=${encodeURIComponent(q)}&tamano=10`,sesion)
      .then(r=>setPersonas(r.resultados)).catch(e=>setError(String(e))),250)
    return()=>clearTimeout(t)
  },[q,sesion])
  return <div className="ast-buscar"><label>Buscar estudiante<input value={q} onChange={e=>setQ(e.target.value)} placeholder="Nombre o documento"/></label>
    {error&&<p role="alert">{error}</p>}{personas.length>0&&<div className="ast-opciones">{personas.map(p=><button key={p.id} type="button" onClick={()=>{seleccionar(p);setQ(`${p.nombres} ${p.apellidos}`);setPersonas([])}}>{p.nombres} {p.apellidos}</button>)}</div>}</div>
}

export function AsistenciaModulo({sesion}:{sesion:Sesion}){
  const contexto = useOutletContext<{ justificacionesPendientes: number } | null>()
  const hayJustificacionesPendientes = sesion.rol === 'COORDINACION' && (contexto?.justificacionesPendientes ?? 0) > 0
  const [tab,setTab]=useState<typeof tabs[number]>('Control diario'),[anio,setAnio]=useState(Number(fechaLima().slice(0,4))),[anios,setAnios]=useState<number[]>([])
  const [fecha,setFecha]=useState(fechaLima()),[secciones,setSecciones]=useState<Seccion[]>([]),[seccionesOferta,setSeccionesOferta]=useState<SeccionOferta[]>([]),[seccion,setSeccion]=useState('')
  const [jornada,setJornada]=useState<Jornada|null>(null),[marcas,setMarcas]=useState<Record<string,string>>({}),[motivo,setMotivo]=useState('')
  const [persona,setPersona]=useState<Persona|null>(null),[historial,setHistorial]=useState<Historial[]>([]),[estadisticas,setEstadisticas]=useState<Estadisticas|null>(null)
  const [justificaciones,setJustificaciones]=useState<Justificacion[]>([]),[adjuntos,setAdjuntos]=useState<Record<string,Array<{id:string;nombre:string}>>>({}),[salidas,setSalidas]=useState<Salida[]>([]),[pendientes,setPendientes]=useState<Pendiente[]>([])
  const [salidaEstado,setSalidaEstado]=useState('AUTORIZADA'),[salidaMotivo,setSalidaMotivo]=useState(''),[salidaFormVersion,setSalidaFormVersion]=useState(0)
  const [justEstado,setJustEstado]=useState('EN_REVISION'),[justTipo,setJustTipo]=useState(''),[justBuscar,setJustBuscar]=useState(''),[justSeccion,setJustSeccion]=useState(''),[justAntiguos,setJustAntiguos]=useState(false),[justRecientes,setJustRecientes]=useState(false),[justPagina,setJustPagina]=useState(1),[justTotal,setJustTotal]=useState(0)
  const [salBuscar,setSalBuscar]=useState(''),[salTipo,setSalTipo]=useState(''),[salSeccion,setSalSeccion]=useState(''),[salDesde,setSalDesde]=useState(''),[salHasta,setSalHasta]=useState(''),[salPagina,setSalPagina]=useState(1),[salTotal,setSalTotal]=useState(0)
  const salidaPendiente=useRef<{firma:string;clave:string}|null>(null)
  const jornadaActual=useRef<Jornada|null>(null),marcasActuales=useRef<Record<string,string>>({})
  const avanceEnCurso=useRef<Promise<Jornada>|null>(null),reintentoAvance=useRef<{firma:string;clave:string}|null>(null)
  const reintentoPublicacion=useRef<{firma:string;clave:string}|null>(null)
  const [estadoAvance,setEstadoAvance]=useState('')
  const [error,setError]=useState(''),[aviso,setAviso]=useState(''),[ocupado,setOcupado]=useState(false)
  const [pendientesCargando,setPendientesCargando]=useState(false),[pendientesError,setPendientesError]=useState(false)
  const ejecutar=async(fn:()=>Promise<void>)=>{setError('');setAviso('');setOcupado(true);try{await fn()}catch(e){setError(String(e))}finally{setOcupado(false)}}
  const urlJustificaciones=()=>`/asistencia/justificaciones/pagina?${new URLSearchParams({anio:String(anio),estado:justEstado,tipo:justTipo,buscar:justBuscar,seccionId:justSeccion,antiguos:String(justAntiguos),recientes:String(justRecientes),pagina:String(justPagina)})}`
  const urlSalidas=()=>`/asistencia/salidas/pagina?${new URLSearchParams({buscar:salBuscar,seccionId:salSeccion,tipo:salTipo,desde:salDesde,hasta:salHasta,pagina:String(salPagina)})}`
  useEffect(()=>{void erp<number[]>('/oferta/anios',sesion).then(a=>setAnios(a)).catch(e=>setError(String(e)))},[sesion])
  useEffect(()=>{
    if(tab==='Control diario') void erp<Seccion[]>(`/asistencia/control?fecha=${fecha}&anio=${anio}`,sesion).then(setSecciones).catch(e=>setError(String(e)))
    if(tab==='Calendario'||tab==='Justificaciones'||tab==='Salidas anticipadas')
      void erp<SeccionOferta[]>(`/oferta/secciones?anio=${anio}`,sesion).then(setSeccionesOferta).catch(e=>setError(String(e)))
    if(tab==='Pendientes') {setPendientesCargando(true);setPendientesError(false);setPendientes([])
      void erp<Pendiente[]>(`/asistencia/pendientes/${anio}`,sesion)
        .then(setPendientes).catch(e=>{setPendientesError(true);setError(String(e))}).finally(()=>setPendientesCargando(false))}
  },[tab,anio,fecha,sesion])
  useEffect(()=>{if(tab!=='Justificaciones')return;const t=setTimeout(()=>void erp<Pagina<Justificacion>>(urlJustificaciones(),sesion).then(r=>{setJustificaciones(r.resultados);setJustTotal(r.total)}).catch(e=>setError(String(e))),200);return()=>clearTimeout(t)},[tab,anio,justEstado,justTipo,justBuscar,justSeccion,justAntiguos,justRecientes,justPagina,contexto?.justificacionesPendientes,sesion])
  useEffect(()=>{if(tab!=='Salidas anticipadas')return;const t=setTimeout(()=>void erp<Pagina<Salida>>(urlSalidas(),sesion).then(r=>{setSalidas(r.resultados);setSalTotal(r.total)}).catch(e=>setError(String(e))),200);return()=>clearTimeout(t)},[tab,salBuscar,salTipo,salSeccion,salDesde,salHasta,salPagina,sesion])
  useEffect(()=>{if(!seccion){setJornada(null);jornadaActual.current=null;return}void erp<Jornada>(`/asistencia/jornadas/${seccion}?fecha=${fecha}`,sesion).then(j=>{jornadaActual.current=j;setJornada(j);marcasActuales.current={};setMarcas({});setEstadoAvance('')}).catch(e=>setError(String(e)))},[seccion,fecha,sesion])
  useEffect(()=>{if(!persona||tab!=='Historial')return;void erp<Historial[]>(`/asistencia/historial/${persona.id}?anio=${anio}`,sesion).then(setHistorial).catch(e=>setError(String(e)))
    void erp<Estadisticas>(`/asistencia/estadisticas/${persona.id}?anio=${anio}`,sesion).then(setEstadisticas).catch(e=>setError(String(e)))},[persona,anio,tab,sesion])
  function cambiarMarcas(nuevas:Record<string,string>){marcasActuales.current=nuevas;setMarcas(nuevas)}
  async function guardarAvance(snapshot:Record<string,string>){
    if(avanceEnCurso.current)await avanceEnCurso.current
    const actual=jornadaActual.current
    if(!actual||!Object.keys(snapshot).length)return actual
    const firma=JSON.stringify([actual.seccionId,actual.fecha,actual.version,Object.entries(snapshot).sort(([a],[b])=>a.localeCompare(b))])
    if(reintentoAvance.current?.firma!==firma)reintentoAvance.current={firma,clave:clave()}
    setEstadoAvance('Guardando avance privado…')
    const tarea=erp<Jornada>(`/asistencia/jornadas/${actual.seccionId}/avance?fecha=${actual.fecha}`,sesion,'PUT',{
      version:actual.version,clave:reintentoAvance.current.clave,marcas:Object.entries(snapshot).map(([personaId,valor])=>({personaId,valor}))})
    avanceEnCurso.current=tarea
    try{const recibida=await tarea;jornadaActual.current=recibida;setJornada(recibida)
      const pendientes=Object.fromEntries(Object.entries(marcasActuales.current).filter(([id,valor])=>snapshot[id]!==valor))
      cambiarMarcas(pendientes);reintentoAvance.current=null;setEstadoAvance('Avance recibido en ERP, aún no publicado.');return recibida
    }catch(e){setEstadoAvance('No se guardó el avance. Reintenta.');setError(String(e));throw e}
    finally{if(avanceEnCurso.current===tarea)avanceEnCurso.current=null}
  }
  useEffect(()=>{if(!jornada||ocupado||!Object.keys(marcas).length)return
    const t=window.setTimeout(()=>{void guardarAvance(marcas).catch(()=>{})},1600)
    return()=>window.clearTimeout(t)
  },[marcas,jornada?.version,seccion,fecha,ocupado])
  useEffect(()=>{if(!Object.keys(marcas).length)return
    const advertir=(evento:BeforeUnloadEvent)=>{evento.preventDefault();evento.returnValue=''}
    window.addEventListener('beforeunload',advertir);return()=>window.removeEventListener('beforeunload',advertir)
  },[marcas])
  async function guardar(){if(!jornada)return;await ejecutar(async()=>{
    if(avanceEnCurso.current)await avanceEnCurso.current
    let j=jornadaActual.current??jornada
    if(Object.keys(marcasActuales.current).length)j=await guardarAvance(marcasActuales.current)??j
    const firma=JSON.stringify([j.seccionId,j.fecha,j.version,motivo])
    if(reintentoPublicacion.current?.firma!==firma)reintentoPublicacion.current={firma,clave:clave()}
    j=await erp<Jornada>(`/asistencia/jornadas/${j.seccionId}/publicar?fecha=${j.fecha}`,sesion,'POST',
      {version:j.version,clave:reintentoPublicacion.current.clave,confirmar:false,motivo})
    reintentoPublicacion.current=null;jornadaActual.current=j;setJornada(j);cambiarMarcas({});setEstadoAvance('');setAviso('Cambios publicados.');
    setSecciones(await erp<Seccion[]>(`/asistencia/control?fecha=${fecha}&anio=${anio}`,sesion))
  })}
  async function resolver(j:Justificacion,aprobar:boolean){const comentario=aprobar?'':prompt('Motivo de rechazo')??'';if(!aprobar&&!comentario.trim())return;
    await ejecutar(async()=>{await erp(`/asistencia/justificaciones/${j.id}/resolver`,sesion,'POST',{aprobar,comentario,version:j.version});window.dispatchEvent(new Event('bbs:justificaciones-actualizadas'));const r=await erp<Pagina<Justificacion>>(urlJustificaciones(),sesion);setJustificaciones(r.resultados);setJustTotal(r.total);setAviso('Decisión registrada y aviso pendiente de entrega al Aula.')})}
  async function registrarSalida(){if(!persona)return;await ejecutar(async()=>{
    const firma=JSON.stringify([persona.id,salidaEstado,salidaMotivo])
    if(salidaPendiente.current?.firma!==firma) salidaPendiente.current={firma,clave:clave()}
    await erp('/asistencia/salidas',sesion,'POST',{personaId:persona.id,estado:salidaEstado,motivo:salidaMotivo,clave:salidaPendiente.current.clave})
    salidaPendiente.current=null;setSalidaMotivo('');setSalidaEstado('AUTORIZADA');setPersona(null);setSalidaFormVersion(v=>v+1);setAviso('Salida registrada.')
    try{const r=await erp<Pagina<Salida>>(urlSalidas(),sesion);setSalidas(r.resultados);setSalTotal(r.total)}
    catch{setError('La salida se registró, pero no se pudo actualizar el listado. Recarga la página para consultarla.')}
  })}
  return <section className="pagina ast"><div className="ast-intro"><p className="etiqueta">CONTROL INSTITUCIONAL</p><p>Asistencia por día y sección. El ERP conserva el expediente oficial.</p></div>
    <div className="ast-filtros"><label>Año escolar<select value={anio} disabled={ocupado||!!Object.keys(marcas).length||!!avanceEnCurso.current} onChange={e=>{setAnio(Number(e.target.value));setSeccion('');setJustSeccion('');setSalSeccion('');setJustPagina(1);setSalPagina(1)}}>{[...new Set([anio,...anios])].sort((a,b)=>b-a).map(a=><option key={a}>{a}</option>)}</select></label>
      {tab==='Control diario'&&<label>Fecha<input type="date" value={fecha} disabled={ocupado||!!Object.keys(marcas).length||!!avanceEnCurso.current} onChange={e=>{setFecha(e.target.value);setSeccion('')}} max={fechaLima()}/></label>}</div>
    <nav className="ast-tabs" aria-label="Áreas de Asistencia">{tabs.map(t=><button key={t} disabled={t!==tab&&(ocupado||!!Object.keys(marcas).length||!!avanceEnCurso.current)} className={tab===t?'activo':''} aria-current={tab===t?'page':undefined} onClick={()=>{setTab(t);setError('');setAviso('')}} aria-label={t==='Justificaciones'&&hayJustificacionesPendientes?'Justificaciones, solicitudes pendientes':undefined}>{t}{t==='Justificaciones'&&hayJustificacionesPendientes&&<span className="ast-punto-pendiente" aria-hidden="true"/>}</button>)}</nav>
    {error&&<p className="ast-error" role="alert">{error}</p>}{aviso&&<p className="ast-ok" role="status">{aviso}</p>}{estadoAvance&&tab==='Control diario'&&<p role="status">{estadoAvance}</p>}
    {tab==='Control diario'&&<div className="ast-grid"><div className="ast-panel"><h3>Secciones lectivas</h3>{!secciones.length?<p>No hay secciones lectivas con calendario habilitado para esta fecha.</p>:secciones.map(s=><button disabled={ocupado||!!Object.keys(marcas).length||!!avanceEnCurso.current} className={'ast-seccion '+(seccion===s.seccionId?'activo':'')} key={s.seccionId} onClick={()=>setSeccion(s.seccionId)}><strong>{s.seccion}</strong><span>{s.marcados}/{s.total} marcas · {s.progreso==='COMPLETA'?'Completa':s.progreso==='INCOMPLETA'?'Incompleta':'Pendiente'}{s.avancePendiente?' · Avances privados':''}{s.cerrada?' · Cerrada':''}</span></button>)}</div>
      <div className="ast-panel"><h3>{seccion?secciones.find(s=>s.seccionId===seccion)?.seccion:'Elige una sección'}</h3>{jornada&&<>{!jornada.lectivo?<p>Día no lectivo: el registro está bloqueado.</p>:<><p>{jornada.alumnos.length} estudiantes · {jornada.cerrada?'Cierre diario aplicado':'Edición disponible'}</p><div className="ast-lista">{jornada.alumnos.map(a=><div key={a.personaId} className="ast-alumno"><div><strong>{a.nombre}</strong><small>{textoMarca(a.visible)}{a.origen==='SISTEMA'?' · Sistema':''}</small></div><div className="ast-marcas" role="group" aria-label={`Asistencia de ${a.nombre}`}>{(['PRESENTE','TARDANZA','FALTA'] as const).map(v=><button key={v} disabled={a.justificada||ocupado} className={(marcas[a.personaId]??a.borrador??a.marca)===v?'activo':''} onClick={()=>cambiarMarcas({...marcasActuales.current,[a.personaId]:v})}>{v[0]}</button>)}</div></div>)}</div><div className="ast-acciones"><button disabled={ocupado} onClick={()=>cambiarMarcas(Object.fromEntries(jornada.alumnos.filter(a=>!a.justificada).map(a=>[a.personaId,'PRESENTE'])))}>Marcar todos presentes</button>{fecha<fechaLima()&&<label>Motivo de regularización<input value={motivo} onChange={e=>setMotivo(e.target.value)}/></label>}{estadoAvance==='No se guardó el avance. Reintenta.'&&<button disabled={ocupado} onClick={()=>void guardarAvance(marcasActuales.current).catch(()=>{})}>Reintentar avance</button>}<button disabled={ocupado||(!Object.keys(marcas).length&&jornada.alumnos.length===0)} onClick={()=>void guardar()}>Publicar marcas</button></div></>}</>}</div></div>}
    {tab==='Historial'&&<div className="ast-panel"><BuscarPersona sesion={sesion} seleccionar={setPersona}/>{persona&&<><h3>{persona.nombres} {persona.apellidos}</h3>{estadisticas&&<div className="ast-metricas"><span>Presencia física: {estadisticas.presenciaFisica==null?'No disponible':estadisticas.presenciaFisica.toFixed(1)+'%'}</span><span>Cobertura: {estadisticas.cobertura==null?'No disponible':estadisticas.cobertura.toFixed(1)+'%'}</span><span>{estadisticas.marcasValidas} marcas / {estadisticas.diasElegibles} días elegibles</span><span>{estadisticas.pendiente} pendientes · {estadisticas.falta} faltas sin justificar</span></div>}{!historial.length?<p>Sin marcas publicadas en este año.</p>:<table><thead><tr><th>Fecha</th><th>Sección</th><th>Estado</th><th>Origen</th></tr></thead><tbody>{historial.map((h,i)=><tr key={i}><td>{h.fecha}</td><td>{h.seccion}</td><td>{textoMarca(h.visible)}{!h.valido?' · Invalidada':''}</td><td>{h.origen}</td></tr>)}</tbody></table>}</>}</div>}
    {tab==='Justificaciones'&&<div className="ast-panel"><h3>Solicitudes · {justTotal}</h3>
      {sesion.rol==='COORDINACION'&&!justAntiguos&&justEstado==='EN_REVISION'&&(contexto?.justificacionesPendientes??0)>justTotal&&<button type="button" onClick={()=>{setJustAntiguos(true);setJustSeccion('');setJustBuscar('');setJustTipo('');setJustPagina(1)}}>Ver también pendientes de años anteriores</button>}
      <div className="ast-filtros"><label>Buscar estudiante<input value={justBuscar} onChange={e=>{setJustBuscar(e.target.value);setJustPagina(1)}} placeholder="Nombre o documento"/></label>
        <label>Estado<select value={justEstado} onChange={e=>{setJustEstado(e.target.value);setJustPagina(1)}}><option value="EN_REVISION">Pendientes de evaluación</option><option value="">Todos</option><option value="APROBADA">Aprobadas</option><option value="RECHAZADA">Rechazadas</option><option value="OBSOLETA">Obsoletas</option></select></label>
        <label>Tipo<select value={justTipo} onChange={e=>{setJustTipo(e.target.value);setJustPagina(1)}}><option value="">Faltas y tardanzas</option><option value="FALTA">Faltas</option><option value="TARDANZA">Tardanzas</option></select></label>
        <label>Sección<select value={justSeccion} onChange={e=>{setJustSeccion(e.target.value);setJustPagina(1)}}><option value="">Todas las secciones</option>{seccionesOferta.map(s=><option key={s.id} value={s.id}>{s.nivel} {s.grado}° {s.nombre}</option>)}</select></label>
        <label>Orden<select value={justRecientes?'recientes':'antiguas'} onChange={e=>{setJustRecientes(e.target.value==='recientes');setJustPagina(1)}}><option value="antiguas">Más antiguas primero</option><option value="recientes">Más recientes primero</option></select></label>
        <label><input type="checkbox" checked={justAntiguos} onChange={e=>{setJustAntiguos(e.target.checked);setJustPagina(1)}}/> Incluir años anteriores</label></div>
      {!justificaciones.length?<p>No hay solicitudes con estos filtros.</p>:<div className="ast-lista">{justificaciones.map(j=><article className="ast-fila" key={j.id}><div><strong>{j.nombre}</strong><p>{j.fecha} · {textoMarca(j.marca)} · {j.estado}</p><p>{j.motivo}</p>{j.comentario&&<small>Resolución: {j.comentario}</small>}<button type="button" disabled={ocupado} onClick={()=>void ejecutar(async()=>{setAdjuntos({...adjuntos,[j.id]:await erp<Array<{id:string;nombre:string}>>(`/asistencia/justificaciones/${j.id}/adjuntos`,sesion)})})}>Ver comprobantes</button>{adjuntos[j.id]?.map(a=><a key={a.id} href={`/api/erp/v1/asistencia/adjuntos/${a.id}`}>{a.nombre}</a>)}</div>{sesion.rol==='COORDINACION'&&j.estado==='EN_REVISION'&&<div className="ast-acciones"><button disabled={ocupado} onClick={()=>void resolver(j,true)}>Aprobar</button><button disabled={ocupado} onClick={()=>void resolver(j,false)}>Rechazar</button></div>}</article>)}</div>}
      <div className="ast-acciones"><button disabled={justPagina<=1} onClick={()=>setJustPagina(p=>p-1)}>Anterior</button><span>Página {justPagina} de {Math.max(1,Math.ceil(justTotal/25))}</span><button disabled={justPagina*25>=justTotal} onClick={()=>setJustPagina(p=>p+1)}>Siguiente</button></div></div>}
    {tab==='Salidas anticipadas'&&<div className="ast-panel"><h3>Registrar salida</h3><BuscarPersona key={salidaFormVersion} sesion={sesion} seleccionar={setPersona}/>{persona&&<p>Estudiante: <strong>{persona.nombres} {persona.apellidos}</strong></p>}<div className="ast-filtros"><label>Tipo de salida<select value={salidaEstado} onChange={e=>setSalidaEstado(e.target.value)}><option value="AUTORIZADA">Autorizada</option><option value="NO_AUTORIZADA">No autorizada</option></select></label><label>Motivo<input value={salidaMotivo} onChange={e=>setSalidaMotivo(e.target.value)}/></label><button disabled={!persona||!salidaMotivo.trim()||ocupado} onClick={()=>void registrarSalida()}>Registrar salida</button></div>
      <h3>Consulta histórica · {salTotal}</h3><div className="ast-filtros"><label>Estudiante<input value={salBuscar} onChange={e=>{setSalBuscar(e.target.value);setSalPagina(1)}} placeholder="Nombre o documento"/></label><label>Sección del año elegido<select value={salSeccion} onChange={e=>{setSalSeccion(e.target.value);setSalPagina(1)}}><option value="">Todas las secciones</option>{seccionesOferta.map(s=><option key={s.id} value={s.id}>{s.nivel} {s.grado}° {s.nombre}</option>)}</select></label><label>Desde<input type="date" value={salDesde} onChange={e=>{setSalDesde(e.target.value);setSalPagina(1)}}/></label><label>Hasta<input type="date" value={salHasta} onChange={e=>{setSalHasta(e.target.value);setSalPagina(1)}}/></label><label>Tipo<select value={salTipo} onChange={e=>{setSalTipo(e.target.value);setSalPagina(1)}}><option value="">Todas</option><option value="AUTORIZADA">Autorizada</option><option value="NO_AUTORIZADA">No autorizada</option></select></label></div>
      {!salidas.length?<p>No hay salidas con estos filtros.</p>:salidas.map(s=><article className="ast-fila" key={s.id}><strong>{s.nombre}</strong><span>{s.seccion} · {s.estado} · {s.ocurridoEn}</span><p>{s.motivo}</p></article>)}
      <div className="ast-acciones"><button disabled={salPagina<=1} onClick={()=>setSalPagina(p=>p-1)}>Anterior</button><span>Página {salPagina} de {Math.max(1,Math.ceil(salTotal/25))}</span><button disabled={salPagina*25>=salTotal} onClick={()=>setSalPagina(p=>p+1)}>Siguiente</button></div></div>}
    {tab==='Calendario'&&<CalendarioAsistencia sesion={sesion} anio={anio} secciones={seccionesOferta}/>}
    {tab==='Pendientes'&&<div className="ast-panel"><h3>Jornadas pendientes</h3>{pendientesCargando?<p role="status">Consultando jornadas pendientes…</p>:pendientesError?<p>No se pudo confirmar el estado de las jornadas. Reintenta la consulta.</p>:!pendientes.length?<p>No hay pendientes registrados para el calendario habilitado.</p>:pendientes.map((p,i)=><button className="ast-seccion" key={i} onClick={()=>{setFecha(p.fecha);setSeccion(p.seccionId);setTab('Control diario')}}><strong>{p.fecha} · {p.seccion}</strong><span>{p.sinMarca} sin marca · {p.causa} · Revisar y regularizar</span></button>)}</div>}
  </section>
}

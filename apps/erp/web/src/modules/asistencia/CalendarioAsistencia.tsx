import {useEffect,useState} from 'react'
import {erp} from '../../shared/api/erp'
import type {Sesion} from '../../shared/api/sesion'

type Calendario={anio:number;inicio:string;fin:string;diasSemana:number[];habilitadoDesde:string;recordatorioHora:string;version:number}
type Excepcion={id:string;fecha:string;seccion_id:string|null;lectivo:boolean;motivo:string;actor_sub:string;decidido_en:string;orden:number}
type Seccion={id:string;nivel:string;grado:number;nombre:string}
type ImpactoBase={anio:number;version:number;registrosAInvalidar:number}
type ImpactoFecha={version:number;registrosAInvalidar:number;registrosRecuperables:number;justificacionesRecuperables:number}
type Pendiente<T>={firma:string;impacto:T}
const diasNombre=['Lunes','Martes','Miércoles','Jueves','Viernes','Sábado','Domingo']
const meses=['Enero','Febrero','Marzo','Abril','Mayo','Junio','Julio','Agosto','Septiembre','Octubre','Noviembre','Diciembre']
const fechaLima=()=>new Intl.DateTimeFormat('en-CA',{timeZone:'America/Lima',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date())
const diaISO=(anio:number,mes:number,dia:number)=>`${anio}-${String(mes).padStart(2,'0')}-${String(dia).padStart(2,'0')}`

export function CalendarioAsistencia({sesion,anio,secciones}:{sesion:Sesion;anio:number;secciones:Seccion[]}){
  const [cal,setCal]=useState<Calendario|null>(null),[excepciones,setExcepciones]=useState<Excepcion[]>([])
  const [inicio,setInicio]=useState(''),[fin,setFin]=useState(''),[dias,setDias]=useState<number[]>([1,2,3,4,5])
  const [mes,setMes]=useState(3),[fecha,setFecha]=useState(''),[lectivo,setLectivo]=useState(false)
  const [alcance,setAlcance]=useState<'colegio'|'secciones'>('colegio'),[seleccionadas,setSeleccionadas]=useState<string[]>([])
  const [motivoBase,setMotivoBase]=useState(''),[motivoFecha,setMotivoFecha]=useState(''),[recuperar,setRecuperar]=useState(true)
  const [basePendiente,setBasePendiente]=useState<Pendiente<ImpactoBase>|null>(null)
  const [fechaPendiente,setFechaPendiente]=useState<Pendiente<ImpactoFecha>|null>(null)
  const [hora,setHora]=useState('16:00'),[ocupado,setOcupado]=useState(false),[cargando,setCargando]=useState(true)
  const [error,setError]=useState(''),[aviso,setAviso]=useState('')
  const coordinacion=sesion.rol==='COORDINACION'
  const baseEditable=coordinacion&&anio===Number(fechaLima().slice(0,4))
  const firmaBase=JSON.stringify([anio,inicio,fin,[...dias].sort()])
  const ids=alcance==='colegio'?[]:[...seleccionadas].sort()
  const firmaFecha=JSON.stringify([fecha,lectivo,ids])
  const baseIgual=!!cal&&inicio===cal.inicio&&fin===cal.fin&&JSON.stringify([...dias].sort())===JSON.stringify([...cal.diasSemana].sort())
  const inicioMes=(new Date(Date.UTC(anio,mes-1,1)).getUTCDay()+6)%7
  const diasMes=new Date(Date.UTC(anio,mes,0)).getUTCDate()

  useEffect(()=>{
    let vigente=true
    setCargando(true);setError('');setAviso('');setBasePendiente(null);setFechaPendiente(null)
    void Promise.all([
      erp<Calendario|null>(`/asistencia/calendario/${anio}`,sesion),
      erp<Excepcion[]>(`/asistencia/excepciones/${anio}`,sesion)
    ]).then(([c,lista])=>{
      if(!vigente)return
      setCal(c);setExcepciones(lista);setInicio(c?.inicio??'');setFin(c?.fin??'')
      setDias(c?.diasSemana??[1,2,3,4,5]);setHora(c?.recordatorioHora.slice(0,5)??'16:00')
      setMes(c?Number(c.inicio.slice(5,7)):3);setFecha(c?.habilitadoDesde??'')
    }).catch(e=>{if(vigente)setError(String(e))}).finally(()=>{if(vigente)setCargando(false)})
    return()=>{vigente=false}
  },[anio,sesion])
  async function ejecutar(accion:()=>Promise<void>){
    setOcupado(true);setError('');setAviso('')
    try{await accion()}catch(e){setBasePendiente(null);setFechaPendiente(null);setError(String(e))}
    finally{setOcupado(false)}
  }
  function cambiarBase(cambio:()=>void){cambio();setBasePendiente(null);setMotivoBase('')}
  function cambiarFecha(cambio:()=>void){cambio();setFechaPendiente(null);setMotivoFecha('');setRecuperar(true)}
  function elegirFecha(valor:string){cambiarFecha(()=>setFecha(valor));if(valor)setMes(Number(valor.slice(5,7)))}
  function alternarDia(dia:number){cambiarBase(()=>setDias(actual=>actual.includes(dia)?actual.filter(d=>d!==dia):[...actual,dia].sort()))}
  async function guardarBase(){await ejecutar(async()=>{
    const propuesta={anio,inicio,fin,diasSemana:dias}
    if(!cal){
      const creado=await erp<Calendario>('/asistencia/calendario',sesion,'POST',propuesta)
      setCal(creado);setFecha(creado.habilitadoDesde);setMes(Number(creado.inicio.slice(5,7)))
      setAviso('Calendario anual habilitado desde '+creado.habilitadoDesde+'.');return
    }
    let impacto=basePendiente?.firma===firmaBase?basePendiente.impacto:null
    if(!impacto){
      impacto=await erp<ImpactoBase>('/asistencia/calendario/impacto',sesion,'POST',propuesta)
      if(impacto.registrosAInvalidar>0){setBasePendiente({firma:firmaBase,impacto});return}
    }
    if(impacto.registrosAInvalidar>0&&!motivoBase.trim()){
      setError('Indica el motivo para invalidar las asistencias afectadas.');return
    }
    const actualizado=await erp<Calendario>('/asistencia/calendario',sesion,'PUT',{
      ...propuesta,version:impacto.version,registrosAInvalidar:impacto.registrosAInvalidar,motivo:motivoBase.trim()||null
    })
    setCal(actualizado);setBasePendiente(null);setMotivoBase('')
    setAviso(impacto.registrosAInvalidar>0
      ?`Calendario actualizado. ${impacto.registrosAInvalidar} asistencias invalidadas con historial conservado.`
      :'Calendario actualizado sin afectar asistencias existentes.')
  })}
  async function guardarFecha(){await ejecutar(async()=>{
    const propuesta={fecha,seccionIds:ids,lectivo}
    let impacto=fechaPendiente?.firma===firmaFecha?fechaPendiente.impacto:null
    if(!impacto){
      impacto=await erp<ImpactoFecha>('/asistencia/excepciones/impacto',sesion,'POST',propuesta)
      if(!lectivo||impacto.registrosRecuperables>0){
        setFechaPendiente({firma:firmaFecha,impacto});setRecuperar(true);return
      }
    }
    if((!lectivo||impacto.registrosRecuperables>0)&&!motivoFecha.trim()){
      setError('Indica el motivo de la decisión de calendario.');return
    }
    await erp('/asistencia/excepciones/lote',sesion,'PUT',{
      ...propuesta,motivo:motivoFecha.trim()||null,recuperar,version:impacto.version,
      registrosAInvalidar:impacto.registrosAInvalidar,
      registrosRecuperables:impacto.registrosRecuperables,
      justificacionesRecuperables:impacto.justificacionesRecuperables
    })
    setExcepciones(await erp<Excepcion[]>(`/asistencia/excepciones/${anio}`,sesion))
    setCal(await erp<Calendario>(`/asistencia/calendario/${anio}`,sesion))
    setFechaPendiente(null);setMotivoFecha('');setRecuperar(true)
    setAviso(lectivo?'Fecha habilitada; la recuperación elegida se aplicó en la misma operación.':'Fecha declarada no lectiva; las asistencias invalidadas conservan su historial.')
  })}
  async function cambiarHora(){await ejecutar(async()=>{
    await erp(`/asistencia/recordatorio/${anio}`,sesion,'PUT',{valor:hora})
    setCal(await erp<Calendario>(`/asistencia/calendario/${anio}`,sesion));setBasePendiente(null)
    setAviso('Hora de recordatorio actualizada.')
  })}

  if(cargando)return <div className="ast-panel"><p role="status">Cargando calendario…</p></div>
  return <div className="ast-panel ast-calendario">
    {error&&<p className="ast-error" role="alert">{error}</p>}{aviso&&<p className="ast-ok" role="status">{aviso}</p>}
    <div className="ast-cal-mes-cabecera"><div><h3>Calendario mensual · {meses[mes-1]} {anio}</h3><p>{cal?`Periodo ${cal.inicio} a ${cal.fin} · Habilitado desde ${cal.habilitadoDesde}`:'Configura el calendario anual para registrar asistencia.'}</p></div>
      <div className="ast-cal-mes-navegacion"><button type="button" disabled={mes===1} onClick={()=>setMes(mes-1)} aria-label="Mes anterior">←</button><button type="button" disabled={mes===12} onClick={()=>setMes(mes+1)} aria-label="Mes siguiente">→</button></div></div>
    <div className="ast-cal-mes" role="group" aria-label={`Días de ${meses[mes-1]} ${anio}`}>
      {diasNombre.map(nombre=><strong key={nombre}>{nombre.slice(0,3)}</strong>)}
      {Array.from({length:inicioMes},(_,i)=><span key={`vacio-${i}`} aria-hidden="true"/>)}
      {Array.from({length:diasMes},(_,i)=>{
        const fechaDia=diaISO(anio,mes,i+1)
        const decisiones=excepciones.filter(e=>e.fecha===fechaDia)
        const enPeriodo=!!cal&&fechaDia>=cal.habilitadoDesde&&fechaDia>=cal.inicio&&fechaDia<=cal.fin
        const diaSemana=((inicioMes+i)%7)+1
        return <button type="button" key={fechaDia} className={fecha===fechaDia?'seleccionado':''}
          onClick={()=>elegirFecha(fechaDia)} aria-pressed={fecha===fechaDia}>
          <span>{i+1}</span><small>{decisiones.length?`${decisiones.length} decisión${decisiones.length===1?'':'es'}`:enPeriodo&&cal?.diasSemana.includes(diaSemana)?'Base lectiva':'Base no lectiva'}</small>
        </button>
      })}</div>
    {cal&&<p className="ast-cal-nota">La base indica la planificación semanal; las decisiones de fecha pueden cambiar el estado efectivo por sección.</p>}

    <div className="ast-cal-bloque"><h3>{cal?'Editar calendario base':'Habilitar calendario anual'}</h3>
      {cal&&!baseEditable&&<p>La edición de la base corresponde a Coordinación durante el año escolar vigente. Puedes consultar su configuración.</p>}
      <div className="ast-filtros"><label>Inicio lectivo<input type="date" value={inicio} disabled={!!cal&&!baseEditable||ocupado} onChange={e=>cambiarBase(()=>setInicio(e.target.value))}/></label>
        <label>Fin lectivo<input type="date" value={fin} disabled={!!cal&&!baseEditable||ocupado} onChange={e=>cambiarBase(()=>setFin(e.target.value))}/></label></div>
      <fieldset className="ast-cal-opciones" disabled={!!cal&&!baseEditable||ocupado}><legend>Días lectivos de la semana</legend><div>{diasNombre.map((nombre,i)=><label key={nombre}><input type="checkbox" checked={dias.includes(i+1)} onChange={()=>alternarDia(i+1)}/>{nombre}</label>)}</div></fieldset>
      {basePendiente?.firma===firmaBase&&<div className="ast-cal-impacto" role="status"><strong>{basePendiente.impacto.registrosAInvalidar} asistencias se invalidarán.</strong><p>Se conservará su historial. Indica el motivo antes de aplicar el cambio.</p><label>Motivo obligatorio<input value={motivoBase} onChange={e=>setMotivoBase(e.target.value)}/></label></div>}
      {(baseEditable||!cal)&&<div className="ast-acciones"><button type="button" disabled={ocupado||!inicio||!fin||!dias.length||baseIgual} onClick={()=>void guardarBase()}>{cal?'Guardar cambios':'Habilitar calendario'}</button></div>}
    </div>

    {cal&&<div className="ast-cal-bloque"><h3>Declarar o reabrir una fecha</h3>
      <div className="ast-filtros"><label>Fecha<input type="date" value={fecha} min={cal.habilitadoDesde} max={cal.fin} disabled={!coordinacion||ocupado} onChange={e=>elegirFecha(e.target.value)}/></label>
        <label>Decisión<select value={lectivo?'lectivo':'no-lectivo'} disabled={!coordinacion||ocupado} onChange={e=>cambiarFecha(()=>setLectivo(e.target.value==='lectivo'))}><option value="no-lectivo">Declarar no lectiva</option><option value="lectivo">Reabrir como lectiva</option></select></label></div>
      <fieldset className="ast-cal-opciones" disabled={!coordinacion||ocupado}><legend>Alcance</legend><div><label><input type="radio" name="alcance-calendario" checked={alcance==='colegio'} onChange={()=>cambiarFecha(()=>setAlcance('colegio'))}/>Todo el colegio</label>
        <label><input type="radio" name="alcance-calendario" checked={alcance==='secciones'} onChange={()=>cambiarFecha(()=>setAlcance('secciones'))}/>Elegir secciones</label></div></fieldset>
      {alcance==='secciones'&&<fieldset className="ast-cal-opciones" disabled={!coordinacion||ocupado}><legend>Secciones afectadas</legend><div>{secciones.map(s=><label key={s.id}><input type="checkbox" checked={seleccionadas.includes(s.id)} onChange={()=>cambiarFecha(()=>setSeleccionadas(actual=>actual.includes(s.id)?actual.filter(id=>id!==s.id):[...actual,s.id]))}/>{s.nivel} {s.grado}° {s.nombre}</label>)}</div></fieldset>}
      {fechaPendiente?.firma===firmaFecha&&<div className="ast-cal-impacto" role="status">
        {lectivo?<><strong>{fechaPendiente.impacto.registrosRecuperables} asistencias y {fechaPendiente.impacto.justificacionesRecuperables} justificaciones pueden recuperarse.</strong><label className="ast-cal-check"><input type="checkbox" checked={recuperar} onChange={e=>setRecuperar(e.target.checked)}/>Recuperar las asistencias anteriores</label></>
          :<strong>{fechaPendiente.impacto.registrosAInvalidar} asistencias se invalidarán; su historial permanecerá.</strong>}
        <label>Motivo obligatorio<input value={motivoFecha} onChange={e=>setMotivoFecha(e.target.value)}/></label></div>}
      {coordinacion&&<div className="ast-acciones"><button type="button" disabled={ocupado||!fecha||fecha<cal.habilitadoDesde||fecha>cal.fin||alcance==='secciones'&&!seleccionadas.length} onClick={()=>void guardarFecha()}>Guardar cambios</button></div>}
      {fecha&&<div className="ast-cal-decisiones"><h4>Decisiones para {fecha}</h4>{excepciones.filter(e=>e.fecha===fecha).length?excepciones.filter(e=>e.fecha===fecha).map(e=><p key={e.id}>{e.lectivo?'Lectiva':'No lectiva'} · {e.seccion_id?secciones.find(s=>s.id===e.seccion_id)?.nombre??'Sección':'Todo el colegio'} · {e.motivo||'Sin motivo requerido'}<small> · {e.actor_sub} · {new Date(e.decidido_en).toLocaleString('es-PE',{timeZone:'America/Lima'})}</small></p>):<p>Sin decisiones particulares para esta fecha.</p>}</div>}
    </div>}
    {cal&&coordinacion&&<div className="ast-cal-bloque"><h3>Recordatorio</h3><div className="ast-filtros"><label>Hora de recordatorio<input type="time" value={hora} onChange={e=>setHora(e.target.value)}/></label><button type="button" disabled={ocupado||hora===cal.recordatorioHora.slice(0,5)} onClick={()=>void cambiarHora()}>Actualizar hora</button></div></div>}
  </div>
}

// @vitest-environment jsdom
import {afterEach,beforeEach,describe,expect,it,vi} from 'vitest'
import {cleanup,render,screen,waitFor,within} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import {MemoryRouter,Outlet,Route,Routes} from 'react-router-dom'
import {AsistenciaModulo} from './AsistenciaModulo'
import type {Sesion} from '../../shared/api/sesion'

const seccion='11111111-1111-1111-1111-111111111111'
const estudiante='22222222-2222-2222-2222-222222222222'
const respuesta=(datos:unknown)=>Promise.resolve(new Response(JSON.stringify(datos),{status:200,headers:{'Content-Type':'application/json'}}))
const sesion=(rol:'DIRECCION'|'COORDINACION'):Sesion=>({autenticado:true,usuario:'ensayo',rol,csrf:'csrf-test'})
function abrir(rol:'DIRECCION'|'COORDINACION'){
  render(<MemoryRouter><Routes><Route element={<Outlet context={{justificacionesPendientes:1}}/>}>
    <Route path="/" element={<AsistenciaModulo sesion={sesion(rol)}/>}/>
  </Route></Routes></MemoryRouter>)
}
beforeEach(()=>{document.cookie='XSRF-TOKEN=csrf-test'})
afterEach(()=>{cleanup();vi.unstubAllGlobals()})

describe('Asistencia ERP',()=>{
  it.each(['DIRECCION','COORDINACION'] as const)('permite a %s gestionar solicitudes y filtra en el servidor',async(rol)=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL)=>{
      const ruta=String(entrada)
      if(ruta.includes('/oferta/anios'))return respuesta([2026])
      if(ruta.includes('/oferta/secciones'))return respuesta([{id:seccion,anio:2026,nivel:'PRIMARIA',grado:3,nombre:'B'}])
      if(ruta.includes('/asistencia/control?'))return respuesta([])
      if(ruta.includes('/asistencia/justificaciones/pagina'))return respuesta({resultados:[{id:'j-1',registroId:'r-1',estudianteId:estudiante,nombre:'Sofía Rojas',marca:'FALTA',fecha:'2026-11-20',estado:'EN_REVISION',motivo:'Consulta',version:1,comentario:null}],total:1,pagina:1,tamano:25})
      throw new Error(`Ruta inesperada: ${ruta}`)
    })
    vi.stubGlobal('fetch',fetchMock);abrir(rol)
    await userEvent.click(screen.getByRole('button',{name:/^Justificaciones/}))
    await screen.findByText('Sofía Rojas')
    expect(screen.getByRole('button',{name:'Aprobar'})).toBeTruthy()
    expect(screen.getByRole('button',{name:'Rechazar'})).toBeTruthy()
    await userEvent.selectOptions(screen.getByRole('combobox',{name:'Sección'}),seccion)
    await waitFor(()=>expect(fetchMock.mock.calls.some(([ruta])=>String(ruta).includes(`seccionId=${seccion}`))).toBe(true))
  })

  it('envía el avance privado antes de publicar y fija la fecha de la jornada abierta',async()=>{
    let version=1
    const fecha=new Intl.DateTimeFormat('en-CA',{timeZone:'America/Lima',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date())
    const jornada=()=>({seccionId:seccion,fecha,lectivo:true,version,confirmada:false,cerrada:false,alertaSinMarcas:false,alumnos:[{personaId:estudiante,nombre:'Sofía Rojas',marca:null,borrador:null,visible:'PENDIENTE',justificada:false,origen:null}]})
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{
      const ruta=String(entrada)
      if(ruta.includes('/oferta/anios'))return respuesta([2026])
      if(ruta.includes('/asistencia/control?'))return respuesta([{seccionId:seccion,seccion:'Primaria 3.º B',fecha,total:1,marcados:0,confirmada:false,cerrada:false,alertaSinMarcas:false,progreso:'PENDIENTE',avancePendiente:false}])
      if(ruta.includes(`/asistencia/jornadas/${seccion}/avance?`)){version++;return respuesta(jornada())}
      if(ruta.includes(`/asistencia/jornadas/${seccion}/publicar?`)){version++;return respuesta(jornada())}
      if(ruta.includes(`/asistencia/jornadas/${seccion}?`))return respuesta(jornada())
      throw new Error(`Ruta inesperada: ${ruta} ${opciones?.method}`)
    })
    vi.stubGlobal('fetch',fetchMock);abrir('COORDINACION')
    await userEvent.click(await screen.findByRole('button',{name:/Primaria 3.º B/}))
    await userEvent.click(within(await screen.findByRole('group',{name:'Asistencia de Sofía Rojas'})).getByRole('button',{name:'P'}))
    await userEvent.click(screen.getByRole('button',{name:'Publicar marcas'}))
    await screen.findByText('Cambios publicados.')
    const operaciones=fetchMock.mock.calls.filter(([,opciones])=>opciones?.method==='PUT'||opciones?.method==='POST')
    expect(operaciones.map(([ruta])=>String(ruta))).toEqual([
      expect.stringContaining(`/avance?fecha=${fecha}`),expect.stringContaining(`/publicar?fecha=${fecha}`)])
    expect(JSON.parse(String(operaciones[0][1]?.body)).marcas).toEqual([{personaId:estudiante,valor:'PRESENTE'}])
  })
})

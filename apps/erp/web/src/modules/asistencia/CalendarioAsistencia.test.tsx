// @vitest-environment jsdom
import {afterEach,beforeEach,describe,expect,it,vi} from 'vitest'
import {cleanup,render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import {CalendarioAsistencia} from './CalendarioAsistencia'
import type {Sesion} from '../../shared/api/sesion'

const sesion:Sesion={autenticado:true,usuario:'ensayo',rol:'COORDINACION',csrf:'csrf-test'}
const calendario={anio:2026,inicio:'2026-03-01',fin:'2026-12-15',diasSemana:[1,2,3,4,5],habilitadoDesde:'2026-03-01',recordatorioHora:'16:00',version:1}
const secciones=[{id:'11111111-1111-1111-1111-111111111111',nivel:'PRIMARIA',grado:3,nombre:'A'},
  {id:'22222222-2222-2222-2222-222222222222',nivel:'PRIMARIA',grado:3,nombre:'B'}]
const respuesta=(datos:unknown)=>Promise.resolve(new Response(JSON.stringify(datos),{status:200,headers:{'Content-Type':'application/json'}}))
beforeEach(()=>{document.cookie='XSRF-TOKEN=csrf-test'})
afterEach(()=>{cleanup();vi.unstubAllGlobals()})

describe('Calendario de Asistencia ERP',()=>{
  it('guarda la base sin paso adicional cuando el impacto es cero',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{
      const ruta=String(entrada)
      if(ruta.endsWith('/asistencia/calendario/2026'))return respuesta(calendario)
      if(ruta.endsWith('/asistencia/excepciones/2026'))return respuesta([])
      if(ruta.endsWith('/asistencia/calendario/impacto'))return respuesta({anio:2026,version:1,registrosAInvalidar:0})
      if(ruta.endsWith('/asistencia/calendario')&&opciones?.method==='PUT')return respuesta({...calendario,fin:'2026-12-16',version:2})
      throw new Error(`Ruta inesperada: ${ruta}`)
    })
    vi.stubGlobal('fetch',fetchMock)
    render(<CalendarioAsistencia sesion={sesion} anio={2026} secciones={secciones}/> )
    await screen.findByDisplayValue('2026-12-15')
    await userEvent.clear(screen.getByLabelText('Fin lectivo'))
    await userEvent.type(screen.getByLabelText('Fin lectivo'),'2026-12-16')
    await userEvent.click(screen.getAllByRole('button',{name:'Guardar cambios'})[0])
    await screen.findByText('Calendario actualizado sin afectar asistencias existentes.')
    const guardado=fetchMock.mock.calls.find(([ruta,opciones])=>String(ruta).endsWith('/asistencia/calendario')&&opciones?.method==='PUT')
    expect(JSON.parse(String(guardado?.[1]?.body))).toMatchObject({version:1,registrosAInvalidar:0,motivo:null})
    expect(screen.queryByLabelText('Motivo obligatorio')).toBeNull()
  })

  it('advierte el impacto de la base y exige motivo antes de aplicar',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{
      const ruta=String(entrada)
      if(ruta.endsWith('/asistencia/calendario/2026'))return respuesta(calendario)
      if(ruta.endsWith('/asistencia/excepciones/2026'))return respuesta([])
      if(ruta.endsWith('/asistencia/calendario/impacto'))return respuesta({anio:2026,version:1,registrosAInvalidar:3})
      if(ruta.endsWith('/asistencia/calendario')&&opciones?.method==='PUT')return respuesta({...calendario,fin:'2026-12-16',version:2})
      throw new Error(`Ruta inesperada: ${ruta}`)
    })
    vi.stubGlobal('fetch',fetchMock)
    render(<CalendarioAsistencia sesion={sesion} anio={2026} secciones={secciones}/> )
    await screen.findByDisplayValue('2026-12-15')
    await userEvent.clear(screen.getByLabelText('Fin lectivo'))
    await userEvent.type(screen.getByLabelText('Fin lectivo'),'2026-12-16')
    const guardar=screen.getAllByRole('button',{name:'Guardar cambios'})[0]
    await userEvent.click(guardar)
    await screen.findByText('3 asistencias se invalidarán.')
    expect(fetchMock.mock.calls.some(([ruta,opciones])=>String(ruta).endsWith('/asistencia/calendario')&&opciones?.method==='PUT')).toBe(false)
    await userEvent.clear(screen.getByLabelText('Fin lectivo'))
    await userEvent.type(screen.getByLabelText('Fin lectivo'),'2026-12-17')
    expect(screen.queryByText('3 asistencias se invalidarán.')).toBeNull()
    await userEvent.click(guardar)
    await screen.findByText('3 asistencias se invalidarán.')
    expect(fetchMock.mock.calls.filter(([ruta])=>String(ruta).endsWith('/asistencia/calendario/impacto'))).toHaveLength(2)
    await userEvent.type(screen.getByLabelText('Motivo obligatorio'),'Corrección del periodo')
    await userEvent.click(guardar)
    await screen.findByText('Calendario actualizado. 3 asistencias invalidadas con historial conservado.')
    const guardado=fetchMock.mock.calls.find(([ruta,opciones])=>String(ruta).endsWith('/asistencia/calendario')&&opciones?.method==='PUT')
    expect(JSON.parse(String(guardado?.[1]?.body))).toMatchObject({version:1,registrosAInvalidar:3,motivo:'Corrección del periodo'})
  })

  it('reabre varias secciones con recuperación seleccionada por defecto',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{
      const ruta=String(entrada)
      if(ruta.endsWith('/asistencia/calendario/2026'))return respuesta(calendario)
      if(ruta.endsWith('/asistencia/excepciones/2026'))return respuesta([])
      if(ruta.endsWith('/asistencia/excepciones/impacto'))return respuesta({version:1,registrosAInvalidar:0,registrosRecuperables:2,justificacionesRecuperables:1})
      if(ruta.endsWith('/asistencia/excepciones/lote')&&opciones?.method==='PUT')return respuesta({version:1,registrosAInvalidar:0,registrosRecuperables:2,justificacionesRecuperables:1})
      throw new Error(`Ruta inesperada: ${ruta}`)
    })
    vi.stubGlobal('fetch',fetchMock)
    render(<CalendarioAsistencia sesion={sesion} anio={2026} secciones={secciones}/> )
    await screen.findByDisplayValue('2026-12-15')
    await userEvent.selectOptions(screen.getByLabelText('Decisión'),'lectivo')
    await userEvent.click(screen.getByLabelText('Elegir secciones'))
    await userEvent.click(screen.getByLabelText('PRIMARIA 3° A'))
    await userEvent.click(screen.getByLabelText('PRIMARIA 3° B'))
    await userEvent.click(screen.getAllByRole('button',{name:'Guardar cambios'})[1])
    await screen.findByText('2 asistencias y 1 justificaciones pueden recuperarse.')
    expect((screen.getByLabelText('Recuperar las asistencias anteriores') as HTMLInputElement).checked).toBe(true)
    await userEvent.type(screen.getByLabelText('Motivo obligatorio'),'Reapertura institucional')
    await userEvent.click(screen.getAllByRole('button',{name:'Guardar cambios'})[1])
    await waitFor(()=>expect(fetchMock.mock.calls.some(([ruta,opciones])=>String(ruta).endsWith('/asistencia/excepciones/lote')&&opciones?.method==='PUT')).toBe(true))
    const guardado=fetchMock.mock.calls.find(([ruta,opciones])=>String(ruta).endsWith('/asistencia/excepciones/lote')&&opciones?.method==='PUT')
    expect(JSON.parse(String(guardado?.[1]?.body))).toMatchObject({recuperar:true,version:1,registrosRecuperables:2,
      justificacionesRecuperables:1,seccionIds:secciones.map(s=>s.id)})
  })
})

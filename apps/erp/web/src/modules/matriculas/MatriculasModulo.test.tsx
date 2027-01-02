// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { MatriculasModulo } from './MatriculasModulo'
import type { Sesion } from '../../shared/api/sesion'

const sesion: Sesion={autenticado:true,usuario:'coordinacion',rol:'COORDINACION',csrf:'csrf-test'}
const seccion='11111111-1111-1111-1111-111111111111', id='22222222-2222-2222-2222-222222222222', persona='33333333-3333-3333-3333-333333333333', guardian='44444444-4444-4444-4444-444444444444'
const ubicacion={id:seccion,anio:2027,nivel:'PRIMARIA',grado:3,nombre:'B'}
const perfil={id:persona,nombres:'Lucía',apellidos:'Paredes',fechaNacimiento:'2015-02-10',documentos:[{principal:true,vigenteHasta:null,tipo:'DNI',pais:'PE',numero:'00000014'}],referencias:{[guardian]:{nombres:'Marta',apellidos:'Paredes'}}}
const contexto={personaId:persona,estudianteValido:true,menor:true,expedientes:[],apoderados:[guardian]}
const fila={id,estudiante:'Lucía Paredes',documento:'00000014',anio:2027,seccion:'PRIMARIA · 3.º · B',estado:'VIGENTE',creadoEn:'2026-11-19T00:00:00Z'}
const respuesta=(data:unknown)=>Promise.resolve(new Response(JSON.stringify(data),{status:200,headers:{'Content-Type':'application/json'}}))
const ficha=(borrador:Record<string,unknown>,estado='BORRADOR')=>({id,personaId:estado==='BORRADOR'?null:persona,anio:estado==='BORRADOR'?null:2027,seccionId:estado==='BORRADOR'?null:seccion,estado,borrador,creadoEn:'2026-11-19T00:00:00Z'})
const abrir=(ruta:string)=>render(<MemoryRouter initialEntries={[ruta]}><Routes><Route path="/matriculas/*" element={<MatriculasModulo sesion={sesion}/>}/></Routes></MemoryRouter>)
function base(ruta:string){if(ruta.endsWith('/matriculas/anios'))return respuesta([2027]);if(ruta.includes('/oferta/secciones')||ruta.includes('/matriculas/secciones'))return respuesta([ubicacion]);if(ruta.includes('/matriculas/resumen?'))return respuesta({VIGENTE:22,BORRADOR:2,RETIRADA:0,FINALIZADA:0});if(ruta.endsWith(`/personas/${persona}`))return respuesta(perfil);if(ruta.endsWith(`/personas/${guardian}`))return respuesta({id:guardian,nombres:'Marta',apellidos:'Paredes',telefono:'900000000',documentos:[],referencias:{}});if(ruta.includes('/integracion/estado?'))return respuesta([]);if(ruta.includes('/personas?'))return respuesta({resultados:[{id:persona,nombres:'Lucía',apellidos:'Paredes',documento:'00000014'}]});return undefined}
beforeEach(()=>{document.cookie='XSRF-TOKEN=csrf-test';Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.setAttribute('open','')}});Object.defineProperty(HTMLDialogElement.prototype,'close',{configurable:true,value:function(this:HTMLDialogElement){this.removeAttribute('open')}})})
afterEach(()=>{cleanup();vi.unstubAllGlobals()})
async function elegirSeccion(){await screen.findByRole('option',{name:'Primaria'});await userEvent.selectOptions(await screen.findByRole('combobox',{name:'Nivel'}),'PRIMARIA');await userEvent.selectOptions(screen.getByRole('combobox',{name:'Grado'}),'3');await userEvent.selectOptions(screen.getByRole('combobox',{name:'Sección'}),seccion)}
describe('Matrículas renovadas',()=>{
  it('muestra la ubicación del expediente histórico sin incluirla en la oferta ordinaria',async()=>{
    vi.stubGlobal('fetch',vi.fn((entrada:RequestInfo|URL)=>{
      const ruta=String(entrada)
      if(ruta.includes('/oferta/secciones'))return respuesta([])
      if(ruta.includes('/matriculas/contexto?'))return respuesta({ ...contexto, apoderados: [] })
      if(ruta.endsWith(`/matriculas/${id}`))return respuesta({
        ...ficha({},'FINALIZADA'),anio:2026,ubicacion:{...ubicacion,anio:2026,grado:1,nombre:'A'},origenSiagie2026:true,
      })
      return base(ruta)
    }))
    abrir(`/matriculas/${id}`)
    const panel=await screen.findByRole('heading',{name:'Información académica'})
    expect(within(panel.closest('section')!).getByText('Primaria')).toBeTruthy()
    expect(within(panel.closest('section')!).getByText('1.º A')).toBeTruthy()
    expect(screen.getByText('Sin proyección')).toBeTruthy()
  })
  it('conserva el borrador al avanzar y volver a los datos del estudiante nuevo',async()=>{
    let borrador:Record<string,unknown>={}
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{const ruta=String(entrada);const b=base(ruta);if(b)return b;if(ruta.includes('/matriculas/contexto?'))return respuesta({personaId:null,estudianteValido:false,menor:null,expedientes:[],apoderados:[]});if(ruta.endsWith('/matriculas')&&opciones?.method==='POST'){borrador=JSON.parse(String(opciones.body)).datos;return respuesta(ficha(borrador))}if(ruta.endsWith(`/matriculas/${id}`))return respuesta(ficha(borrador));throw new Error(`Ruta inesperada: ${ruta}`)})
    vi.stubGlobal('fetch',fetchMock);abrir('/matriculas/nueva');await userEvent.click(await screen.findByRole('button',{name:/registrar estudiante nuevo/i}));await userEvent.type(screen.getByRole('textbox',{name:'Nombres'}),'Lucía');await userEvent.type(screen.getByRole('textbox',{name:'Apellidos'}),'Paredes');await userEvent.type(screen.getByRole('textbox',{name:'Número de documento'}),'00000014');await userEvent.type(screen.getByLabelText('Nacimiento'),'2015-02-10');await elegirSeccion();await waitFor(()=>expect(fetchMock.mock.calls.some(([r])=>String(r).includes('numero=00000014'))).toBe(true));await userEvent.click(screen.getByRole('button',{name:/siguiente: apoderado/i}));await screen.findByRole('heading',{name:'02 · Apoderado'});expect(borrador).toMatchObject({nombres:'Lucía',apellidos:'Paredes',anio:2027,seccionId:seccion});await userEvent.click(screen.getByRole('button',{name:/anterior/i}));expect((screen.getByRole('textbox',{name:'Nombres'}) as HTMLInputElement).value).toBe('Lucía')
  })
  it('consulta páginas y filtros del servidor y conserva el filtro al volver',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL)=>{const ruta=String(entrada);const b=base(ruta);if(b)return b;if(ruta.includes('/matriculas/contexto?'))return respuesta(contexto);if(ruta.endsWith(`/matriculas/${id}`))return respuesta(ficha({personaId:persona,anio:2027,seccionId:seccion},'VIGENTE'));if(ruta.includes('/matriculas?')){const q=new URL(ruta,'http://localhost').searchParams;const resultados=q.has('buscar')?[fila]:Array.from({length:q.get('pagina')==='1'?7:15},(_,i)=>({...fila,id:`expediente-${q.get('pagina')}-${i}`,estudiante:`Alumno ${q.get('pagina')}-${i}`}));return respuesta({resultados,total:q.has('buscar')?1:22,pagina:Number(q.get('pagina')),tamano:15})}throw new Error(`Ruta inesperada: ${ruta}`)})
    vi.stubGlobal('fetch',fetchMock);abrir('/matriculas');await screen.findByText('Alumno 0-0');expect(screen.getByText('22 resultados')).toBeTruthy();await userEvent.click(screen.getByRole('button',{name:'Siguiente'}));await screen.findByText('Alumno 1-0');await userEvent.type(screen.getByRole('textbox',{name:'Nombre o documento'}),'00000014');await userEvent.click(await screen.findByRole('link',{name:'Lucía Paredes'}));await screen.findByRole('heading',{name:'Lucía Paredes'});await userEvent.click(screen.getByRole('button',{name:/← Matrículas/}));await screen.findByRole('link',{name:'Lucía Paredes'});expect((screen.getByRole('textbox',{name:'Nombre o documento'}) as HTMLInputElement).value).toBe('00000014');expect(fetchMock.mock.calls.some(([r])=>String(r).includes('pagina=1&tamano=15'))).toBe(true)
  })
  it('advierte el expediente duplicado antes de guardar',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{const ruta=String(entrada);const b=base(ruta);if(b)return b;if(ruta.includes('/matriculas/contexto?'))return respuesta({...contexto,expedientes:[{id,estado:'VIGENTE'}]});throw new Error(`Ruta inesperada: ${ruta} ${opciones?.method}`)})
    vi.stubGlobal('fetch',fetchMock);abrir('/matriculas/nueva');await userEvent.type(await screen.findByRole('textbox',{name:'Buscar estudiante'}),'Lucía');await userEvent.click(await screen.findByRole('button',{name:/Lucía Paredes/}));await screen.findByRole('link',{name:'Abrir expediente existente'});await elegirSeccion();await userEvent.click(screen.getByRole('button',{name:/siguiente: apoderado/i}));expect(fetchMock.mock.calls.some(([,o])=>o?.method==='POST')).toBe(false)
  })
  it('reutiliza vínculo vigente sin recrear al apoderado y confirma por API',async()=>{
    let borrador:Record<string,unknown>={personaId:persona,anio:2027,seccionId:seccion};const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{const ruta=String(entrada);const b=base(ruta);if(b)return b;if(ruta.includes('/matriculas/contexto?'))return respuesta(contexto);if(ruta.endsWith(`/matriculas/${id}/confirmar`))return respuesta(ficha(borrador,'VIGENTE'));if(ruta.endsWith(`/matriculas/${id}`)){if(opciones?.method==='PUT')borrador=JSON.parse(String(opciones.body)).datos;return respuesta(ficha(borrador))}throw new Error(`Ruta inesperada: ${ruta}`)})
    vi.stubGlobal('fetch',fetchMock);abrir(`/matriculas/${id}`);await screen.findByRole('button',{name:'Cambiar'});await waitFor(()=>expect(fetchMock.mock.calls.some(([r])=>String(r).includes('/matriculas/contexto?'))).toBe(true));await userEvent.click(screen.getByRole('button',{name:/siguiente: apoderado/i}));await userEvent.click(await screen.findByRole('button',{name:/Marta Paredes · Reutilizar/}));await userEvent.click(screen.getByRole('button',{name:/siguiente: revisión/i}));const confirmar=await screen.findByRole('button',{name:'Confirmar matrícula'});await waitFor(()=>expect(confirmar.hasAttribute('disabled')).toBe(false));await userEvent.click(confirmar);await userEvent.click(within(screen.getByRole('dialog')).getByRole('button',{name:'Confirmar matrícula'}));await screen.findByRole('heading',{name:'Información académica'});expect(borrador.apoderado).toEqual({personaId:guardian});expect(fetchMock.mock.calls.some(([r,o])=>String(r).endsWith('/confirmar')&&o?.method==='POST')).toBe(true)
  })
  it('exige DESCARTAR y conserva las demás matrículas',async()=>{
    const fetchMock=vi.fn((entrada:RequestInfo|URL,opciones?:RequestInit)=>{const ruta=String(entrada);const b=base(ruta);if(b)return b;if(ruta.endsWith(`/matriculas/${id}`)&&opciones?.method==='DELETE')return Promise.resolve(new Response(null,{status:204}));if(ruta.endsWith(`/matriculas/${id}`))return respuesta(ficha({nombres:'Erróneo'}));if(ruta.includes('/matriculas?'))return respuesta({resultados:[],total:0,pagina:0,tamano:15});throw new Error(`Ruta inesperada: ${ruta}`)})
    vi.stubGlobal('fetch',fetchMock);abrir(`/matriculas/${id}`);await userEvent.click(await screen.findByText('Más acciones ▾'));await userEvent.click(screen.getByRole('button',{name:'Descartar borrador'}));expect(screen.getByRole('button',{name:'Descartar definitivamente'}).hasAttribute('disabled')).toBe(true);await userEvent.type(screen.getByRole('textbox',{name:'Escribe DESCARTAR para confirmar'}),'DESCARTAR');await userEvent.click(screen.getByRole('button',{name:'Descartar definitivamente'}));await screen.findByRole('heading',{name:'Expedientes'});expect(fetchMock.mock.calls.some(([r,o])=>String(r).endsWith(`/matriculas/${id}`)&&o?.method==='DELETE')).toBe(true)
  })
})

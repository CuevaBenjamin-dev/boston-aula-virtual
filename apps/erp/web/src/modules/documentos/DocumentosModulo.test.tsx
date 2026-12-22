// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router-dom'
import { DocumentosModulo } from './DocumentosModulo'
import type { Sesion } from '../../shared/api/sesion'

const sesion: Sesion = { autenticado: true, usuario: 'ensayo', rol: 'COORDINACION', csrf: 'ensayo' }
const base = '/api/erp/v1/documentos/siagie/lotes'
const lote = { id: 'ensayo', estado: 'RECIBIENDO', cantidad: 2, terminados: 0,
  archivos: [{ posicion: 1, estado: 'PENDIENTE' }, { posicion: 2, estado: 'ESPERANDO' }] }
const json = (valor: unknown, status = 200) => new Response(JSON.stringify(valor), {
  status, headers: { 'Content-Type': 'application/json' },
})

afterEach(() => { cleanup(); vi.unstubAllGlobals() })

it('recupera la recepción, envía solo la posición pendiente y muestra el diagnóstico', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  let recibido = false
  let iniciado = false
  const final = { ...lote, estado: 'TERMINADO', terminados: 2, archivos: [
    { posicion: 1, estado: 'REVISION', diagnostico: {
      pdf: { datos: { dni: '00123456' }, paginas: 3,
        tutor: [{ pagina: 2, ancho: 100, alto: 23, x: 10, y: 40, estado: 'ESPACIO_LIMITADO' }], direccion: [] },
      conciliacion: { estudiante: { estado: 'FALTANTE' } },
    } },
    { posicion: 2, estado: 'ERROR', diagnostico: { codigo: 'FORMATO_INVALIDO' } },
  ] }
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return json(lote)
    if (url === base + '/configuracion-incorporacion') return json({ habilitado: true })
    if (url === base + '/ensayo/incorporaciones') return json([])
    if (url === base && init.method === 'GET') return json([])
    if (url === base + '/ensayo/archivos/2' && init.method === 'PUT') {
      recibido = true
      expect(init.body).toBeInstanceOf(File)
      expect(init.headers).toMatchObject({ 'X-XSRF-TOKEN': 'ensayo' })
      return new Response(null, { status: 204 })
    }
    if (url === base + '/ensayo') return json(iniciado ? final : {
      ...lote, archivos: lote.archivos.map(a => recibido ? { ...a, estado: 'PENDIENTE' } : a),
    })
    if (url === base + '/ensayo/diagnosticar') {
      iniciado = true
      return json({ ...lote, estado: 'PROCESANDO' }, 202)
    }
    throw new Error('Solicitud inesperada')
  })
  vi.stubGlobal('fetch', fetchMock)
  render(<DocumentosModulo sesion={sesion} />)
  await screen.findByText('Posiciones pendientes: 2.')
  fireEvent.change(screen.getByLabelText(/Selecciona los archivos pendientes/), {
    target: { files: [new File(['PDF sintético'], 'ensayo.pdf', { type: 'application/pdf' })] },
  })
  fireEvent.click(screen.getByRole('button', { name: 'Cargar libretas' }))
  await waitFor(() => expect(iniciado).toBe(true))
  await act(() => new Promise(resolve => setTimeout(resolve, 1050)))
  await screen.findByText('2 de 2 revisados')
  fireEvent.click(screen.getByRole('button', { name: 'Ver diagnóstico del PDF 1' }))
  expect(screen.getByText('00123456')).toBeTruthy()
  expect(screen.getByText('No encontrado')).toBeTruthy()
  expect(screen.getByText(/Página 2 de 3 · Espacio limitado/)).toBeTruthy()
  expect(fetchMock.mock.calls.filter(([, opts]) => opts.method === 'PUT')).toHaveLength(1)
})

it('envía el ámbito y la cantidad esperada del lote organizado', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  const limitado = { id: 'ensayo', estado: 'RECIBIENDO', cantidad: 1, terminados: 0,
    modoPublicacion: 'CONFIRMADA', archivos: [{ posicion: 1, estado: 'ESPERANDO' }] }
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return new Response(null, { status: 204 })
    if (url === base + '/configuracion-incorporacion') return json({ habilitado: true })
    if (url === base && init.method === 'GET') return json([])
    if (url === base && init.method === 'POST') return json(limitado, 201)
    if (url.endsWith('/archivos/1')) return new Response(null, { status: 204 })
    if (url.endsWith('/diagnosticar')) return json({ ...limitado, estado: 'PROCESANDO' }, 202)
    if (url.endsWith('/ensayo')) return json({ ...limitado, estado: 'PROCESANDO' })
    throw new Error('Solicitud inesperada')
  })
  vi.stubGlobal('fetch',fetchMock)
  render(<DocumentosModulo sesion={sesion} />)
  fireEvent.change(await screen.findByLabelText('Clasificación'), { target: { value: 'AMBITO' } })
  fireEvent.change(screen.getByLabelText('Grado'), { target: { value: '2' } })
  fireEvent.change(screen.getByLabelText('Sección'), { target: { value: 'a' } })
  fireEvent.change(screen.getByLabelText('Libretas esperadas (opcional)'), { target: { value: '32' } })
  fireEvent.change(screen.getByLabelText('Archivos PDF'), {
    target: { files: [new File(['PDF ficticio'], 'ensayo.pdf', { type: 'application/pdf' })] },
  })
  fireEvent.click(screen.getByRole('button', { name: 'Cargar libretas' }))
  await screen.findByText('Procesando')
  const alta = fetchMock.mock.calls.find(([url, init]) => url === base && init.method === 'POST')
  expect(JSON.parse(String(alta?.[1].body))).toEqual({ cantidad: 1, modoPublicacion: 'CONFIRMADA',
    grupo: { anio: 2026, nivel: 'PRIMARIA', grado: 2, seccion: 'A' }, esperados: 32, correcciones: false })
})

it('solicita confirmación y recupera la incorporación histórica y su estado de cuenta', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  const confirmacion = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true)
  vi.stubGlobal('confirm', confirmacion)
  const final = { ...lote, estado: 'TERMINADO', terminados: 2, archivos: [
    { posicion: 1, estado: 'DIAGNOSTICADO', diagnostico: {
      conciliacion: { estudiante: { estado: 'FALTANTE' } },
      pdf: { datos: { anio: 2026 }, paginas: 1, tutor: [], direccion: [] },
    } },
  ] }
  const resultado = { posicion: 1, estado: 'INCORPORADO', cuentaEstudiante: 'CONFIRMADA',
    motivo: 'Fecha de nacimiento pendiente',
    vinculos: { estudianteId: 'alumno-ficticio', matriculaId: 'expediente-ficticio', estadoMatricula: 'FINALIZADA',
      nivel: 'PRIMARIA', grado: 1, seccion: 'A',
      tutor: { id: 'tutor-ficticio', personaId: null, nombre: 'Tutor Ficticio', tutoriaRegistrada: true } } }
  let incorporado = false
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return json(final)
    if (url === base) return json([])
    if (url === base + '/configuracion-incorporacion') return json({ habilitado: true })
    if (url === base + '/ensayo/incorporaciones') return json(incorporado ? [resultado] : [])
    if (url === base + '/ensayo/incorporar' && init.method === 'POST') {
      incorporado = true
      return json([resultado])
    }
    throw new Error('Solicitud inesperada')
  }))
  render(<MemoryRouter><DocumentosModulo sesion={sesion} /></MemoryRouter>)
  const boton = await screen.findByRole('button', { name: 'Confirmar incorporación del lote' })
  fireEvent.click(boton)
  expect(incorporado).toBe(false)
  fireEvent.click(boton)
  await screen.findByText('Incorporación completada')
  expect(screen.queryByText('Datos pendientes de regularización')).toBeNull()
  expect(screen.queryByText('Fecha de nacimiento pendiente')).toBeNull()
  expect(screen.getByText('Cuenta de estudiante · Confirmada por Identidad')).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Ver diagnóstico del PDF 1' }))
  expect(screen.getByRole('link', { name: 'Ver ficha del estudiante' }).getAttribute('href')).toBe('/personas/alumno-ficticio')
  expect(screen.getByRole('link', { name: 'Tutor Ficticio' }).getAttribute('href')).toBe('/personas/tutores-siagie/tutor-ficticio')
  expect(screen.getByRole('link', { name: 'Ver expediente de matrícula' }).getAttribute('href')).toBe('/matriculas/expediente-ficticio')
  const original = screen.getByText('Ver conciliación anterior a la incorporación').closest('details')
  expect(original?.open).toBe(false)
  expect(original?.textContent).toContain('No encontrado')
})

it('permite a Coordinación confirmar todo el ámbito incorporado', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  const posiciones = Array.from({ length: 17 }, (_, i) => i + 1)
  const final = { ...lote, modoPublicacion: 'CONFIRMADA', estado: 'TERMINADO', terminados: 17, cantidad: 17,
    archivos: posiciones.map(posicion => ({ posicion, estado: 'REVISION' })) }
  const ambito = { anio: 2026, nivel: 'PRIMARIA', grado: 5, seccion: '' }
  let autorizaron = false
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return json(final)
    if (url === base || url.endsWith('/incorporaciones')) return json([])
    if (url.endsWith('/configuracion-incorporacion')) return json({ habilitado: true })
    if (url.endsWith('/libretas')) return json(posiciones.map(posicion => ({ posicion, estado: autorizaron ? 'EN_COLA' : 'TUTOR' })))
    if (url.endsWith('/libretas/grupos')) return json([])
    if (url.endsWith('/tutorias-pendientes')) return json([{
      posiciones, ambito, fichaId: 'tutor-ficticio', provisional: true,
      firma: { tutoriaId: 'tutoria', titular: 'Ada Paz', nombrePdf: 'PAZ, ADA EJEMPLO',
        fecha: '2026-12-18', versiones: [{ id: 'firma', etiqueta: 'Firma 2026', numero: 1 }] },
    }])
    if (url.endsWith('/1/tutor') && init.method === 'POST') {
      expect(JSON.parse(String(init.body))).toEqual({ tutoriaId: 'tutoria', versionId: 'firma', sustento: 'Verificado' })
      autorizaron = true
      return new Response(null, { status: 204 })
    }
    throw new Error('Solicitud inesperada')
  })
  vi.stubGlobal('fetch',fetchMock)
  render(<MemoryRouter><DocumentosModulo sesion={sesion} /></MemoryRouter>)
  const resumen = await screen.findByText(/Confirmar tutoría.*17 libretas/)
  fireEvent.click(resumen)
  expect(screen.getByText('Publicación con confirmación')).toBeTruthy()
  expect(screen.getByRole('link', { name: 'Ver ficha provisional' }).getAttribute('href')).toBe('/personas/tutores-siagie/tutor-ficticio')
  fireEvent.change(screen.getByLabelText('Sustento de la autorización'), { target: { value: 'Verificado' } })
  fireEvent.click(screen.getByRole('button', { name: 'Vincular tutor y autorizar firma' }))
  await waitFor(() => expect(autorizaron).toBe(true))
  expect(fetchMock.mock.calls.filter(([, init]) => init.method === 'POST')).toHaveLength(1)
})

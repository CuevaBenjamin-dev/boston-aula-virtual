import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { api } from '../api';

type Libreta = {
  id: string;
  anio: number;
  nivel: 'PRIMARIA' | 'SECUNDARIA';
  grado: number;
  seccion: string;
  numero: number;
  publicadaEn: string;
};

export function InicioEstudiante({ nombre }: { nombre?: string }) {
  return <section className="section">
    <div className="page-head"><div><h1>{nombre ? `Bienvenido, ${nombre}` : 'Bienvenido al Aula Virtual'}</h1></div></div>
    <div className="panel list-row">
      <div><strong>Libretas escolares</strong><span>Consulta y descarga los documentos publicados a tu nombre.</span></div>
      <Link className="button primary" to="/documentos">Ver mis documentos</Link>
    </div>
  </section>;
}

export default function DocumentosEstudiante({ usuario }: { usuario: string }) {
  const { data, isPending, isError, refetch } = useQuery({
    queryKey: ['documentos-propios', usuario],
    queryFn: () => api<Libreta[]>('/documentos', { cache: 'no-store' }),
    staleTime: 0,
    gcTime: 0,
  });
  if (isPending) return <p role="status">Cargando tus documentos…</p>;
  if (isError) return <div className="alert" role="alert">
    <p>No se pudieron consultar tus documentos.</p>
    <button className="button secondary" onClick={() => void refetch()}>Reintentar</button>
  </div>;
  if (!data.length) return <p className="empty">Todavía no tienes libretas publicadas.</p>;
  return <section className="section" aria-label="Libretas publicadas"><div className="list">
    {data.map(libreta => {
      const ruta = '/api/aula/documentos/' + libreta.id;
      const nivel = libreta.nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria';
      return <article className="panel list-row stack-mobile" key={libreta.id}>
        <div><h2>Libreta {libreta.anio}</h2><span>{nivel} · {libreta.grado}.º {libreta.seccion}</span>
          <span>Edición {libreta.numero} · {new Date(libreta.publicadaEn).toLocaleDateString('es-PE')}</span></div>
        <div className="row-actions">
          <a className="button secondary" href={ruta} target="_blank" rel="noopener noreferrer">Ver PDF</a>
          <a className="button primary" href={ruta + '?descargar=true'} download>Descargar PDF</a>
        </div>
      </article>;
    })}
  </div></section>;
}

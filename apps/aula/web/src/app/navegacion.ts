import type {Perfil} from '../api';

export type ItemMenu = [ruta: string, etiqueta: string];

export const menu: Record<Perfil['tipo'], ItemMenu[]> = {
  ESTUDIANTE:[['/','Inicio'],['/documentos','Mis documentos'],['/plan-lector','Plan Lector 2027'],['/cuenta','Mi cuenta']],
  DOCENTE:[['/','Inicio'],['/documentos','Mis documentos'],['/cuenta','Mi cuenta']],
  COORDINACION:[['/','Inicio'],['/cursos','Cursos y secciones'],['/materiales','Mis materiales'],['/historial','Historial académico'],['/docentes','Docentes'],['/reportes','Seguimiento y reportes'],['/tareas','Tareas y evaluaciones'],['/clases','Clases virtuales'],['/grabaciones','Grabaciones'],['/notificaciones','Bandeja de mensajes'],['/cuenta','Mi cuenta']],
  ADMINISTRADOR:[['/','Inicio'],['/usuarios','Usuarios y accesos'],['/historial','Historial académico'],['/modulos','Módulos del aula'],['/clases','Control de clases virtuales'],['/grabaciones','Grabaciones'],['/notificaciones','Bandeja de mensajes'],['/cuenta','Mi cuenta']]
};

const adicionales: ItemMenu[] = [
  ['/cursos','Mis cursos'],['/materiales','Mis materiales'],['/tareas','Tareas y evaluaciones'],
  ['/clases','Clases virtuales'],['/grabaciones','Grabaciones'],['/asistencia','Asistencia'],
  ['/notificaciones','Bandeja de mensajes'],
];

export function moduloDeRuta(path: string): string | undefined {
  const raiz=path.split('/')[1];
  if (!raiz) return 'inicio';
  if (raiz==='plan-lector') return 'documentos';
  if (['cursos','materiales','tareas','notas'].includes(raiz)) return 'academico';
  if (['documentos','cuenta','clases','grabaciones','asistencia','notificaciones'].includes(raiz)) return raiz;
}

export function menuVisible(perfil: Perfil, modulos?: {clasesYGrabaciones:boolean}, developer=false): ItemMenu[] {
  const entradas=perfil.modulosAula
    ? [...menu[perfil.tipo].filter(([ruta])=>ruta!=='/plan-lector'),...adicionales].filter(([ruta])=>
        perfil.modulosAula?.includes(moduloDeRuta(ruta) ?? ''))
    : menu[perfil.tipo];
  const items=entradas.filter(([,label])=>modulos?.clasesYGrabaciones!==false||!['Clases virtuales','Grabaciones','Control de clases virtuales'].includes(label));
  if(perfil.tipo==='ADMINISTRADOR'&&perfil.developer&&developer)items.push(['/almacenamiento','Almacenamiento'],['/integraciones','Integraciones'],['/seguridad','Seguridad y auditoría'],['/estado','Estado del sistema']);
  return items;
}

export function tituloRuta(path: string, tipo: Perfil['tipo']): string {
  if(path.startsWith('/cursos/'))return 'Curso';
  if(path.startsWith('/clases/'))return 'Clase virtual';
  if(path.startsWith('/tareas/'))return 'Tarea';
  if(path.startsWith('/notas/'))return 'Nota';
  return [...menu[tipo],...adicionales].find(([ruta])=>ruta===path)?.[1]||'Aula Virtual';
}

export type RutaAplicacion =
  | {path:string; vista:'academico'; pagina?:string}
  | {path:string; vista:'operacion'; pagina:string}
  | {path:string; vista:'redireccion'};

// Contratos de URL existentes: el acceso efectivo permanece en la API y las páginas.
export const rutasAplicacion: RutaAplicacion[] = [
  {path:'/',vista:'academico',pagina:'inicio'},
  {path:'/cuenta',vista:'operacion',pagina:'cuenta'},
  {path:'/pagos',vista:'operacion',pagina:'pagos'},
  {path:'/modulos',vista:'operacion',pagina:'modulos'},
  {path:'/integraciones',vista:'operacion',pagina:'integraciones'},
  {path:'/almacenamiento',vista:'operacion',pagina:'almacenamiento'},
  {path:'/seguridad',vista:'operacion',pagina:'seguridad'},
  {path:'/estado',vista:'operacion',pagina:'estado'},
  {path:'/usuarios',vista:'operacion',pagina:'usuarios'},
  {path:'/docentes',vista:'academico',pagina:'docentes'},
  {path:'/reportes',vista:'academico',pagina:'reportes'},
  {path:'/cursos/:cursoId',vista:'academico',pagina:'curso'},
  {path:'/tareas/:tareaId',vista:'academico',pagina:'tarea'},
  {path:'/notas/:notaId',vista:'academico',pagina:'nota'},
  {path:'/clases/:claseId',vista:'academico',pagina:'clase'},
  {path:'/:pagina',vista:'academico'},
  {path:'*',vista:'redireccion'}
];

create extension if not exists vector;

-- ponytail: sin índice vectorial; con unos mil fragmentos el recorrido exacto basta. Agregar HNSW pasados unos 50 mil.
create table fragmentos (
    id             text primary key,
    articulo_id    text    not null,
    coleccion      text    not null,
    laboral        boolean not null,
    norma          text,
    numero         text,
    titulo         text,
    nota           text,
    url            text,
    parte          int     not null,
    texto          text    not null,
    articulo_texto text    not null,
    embedding      vector(1024), -- null si se cargó sin llave de Voyage
    busqueda       tsvector generated always as (to_tsvector('spanish', coalesce(titulo, '') || ' ' || texto)) stored
);

create index fragmentos_busqueda on fragmentos using gin (busqueda);

-- Una sola fila: la huella del corpus y del modelo con que se indexó.
create table corpus (
    huella text not null
);

create table respuestas (
    coleccion text,
    clave     text,
    trozos    jsonb not null,
    creada    timestamptz default now(),
    primary key (coleccion, clave)
);

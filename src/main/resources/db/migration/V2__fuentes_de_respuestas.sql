-- Las citas de una respuesta guardada son posiciones en la lista de fuentes con que se redactó: se guarda esa lista.
alter table respuestas add column fuentes text[] not null default '{}';

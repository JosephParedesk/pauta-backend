package co.pauta.consultas.domain;

/**
 * Un artículo de una norma o del reglamento. El {@code id} es un slug estable ({@code cst-186}, {@code et-468-1},
 * {@code trigal-12}) que la respuesta cita. {@code laboral} marca las normas que también entran al alcance «Reglamento».
 * {@code nota} (última modificación) y {@code url} pueden ser {@code null}.
 */
public record Articulo(String id, Coleccion coleccion, String norma, String numero, String titulo,
                       String nota, String texto, String url, boolean laboral) {
}

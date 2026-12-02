package co.pauta.consultas.domain;

/** Un trozo de un artículo (id {@code <articulo>#<parte>}); {@code texto} empieza con el encabezado del artículo. */
public record Fragmento(String id, Articulo articulo, int parte, String texto) {
}

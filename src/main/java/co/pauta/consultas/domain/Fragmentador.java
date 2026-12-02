package co.pauta.consultas.domain;

import java.util.ArrayList;
import java.util.List;

/** Parte un artículo en fragmentos de a lo sumo {@value #MAX} caracteres, cortando en párrafos (o en punto). */
public final class Fragmentador {

    static final int MAX = 1200;

    private Fragmentador() {
    }

    public static List<Fragmento> partir(Articulo a) {
        String enc = a.norma() + ", artículo " + a.numero() + ". " + a.titulo() + "\n";
        List<String> partes = new ArrayList<>();
        if (enc.length() + a.texto().length() <= MAX) {
            partes.add(enc + a.texto());
        } else {
            int cupo = MAX - enc.length();
            if (cupo <= 0) {
                throw new IllegalArgumentException("El encabezado no deja espacio: " + a.id());
            }
            StringBuilder actual = new StringBuilder();
            for (String p : a.texto().split("\\R\\s*\\R")) {
                for (String trozo : cortar(p, cupo)) {
                    if (actual.length() > 0 && actual.length() + 2 + trozo.length() > cupo) {
                        partes.add(enc + actual);
                        actual.setLength(0);
                    }
                    if (actual.length() > 0) {
                        actual.append("\n\n");
                    }
                    actual.append(trozo);
                }
            }
            if (actual.length() > 0) {
                partes.add(enc + actual);
            }
        }
        List<Fragmento> out = new ArrayList<>();
        for (int i = 0; i < partes.size(); i++) {
            out.add(new Fragmento(a.id() + "#" + i, a, i, partes.get(i)));
        }
        return out;
    }

    /** Un párrafo que excede el cupo se corta en el último punto antes del límite (o duro si no hay). */
    private static List<String> cortar(String p, int cupo) {
        List<String> r = new ArrayList<>();
        p = p.strip();
        while (p.length() > cupo) {
            int punto = p.lastIndexOf('.', cupo - 1);
            int fin = punto > 0 ? punto + 1 : cupo;
            r.add(p.substring(0, fin).strip());
            p = p.substring(fin).strip();
        }
        if (!p.isEmpty()) {
            r.add(p);
        }
        return r;
    }
}

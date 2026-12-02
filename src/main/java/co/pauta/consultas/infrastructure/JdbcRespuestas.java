package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Respuestas;
import co.pauta.consultas.application.Trozo;
import co.pauta.consultas.domain.Coleccion;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Respuestas guardadas como jsonb: {@code [{"texto":"..."},{"fuente":2,"citado":"..."}]}. */
public class JdbcRespuestas implements Respuestas {

    private final ObjectMapper json = new ObjectMapper();
    private final JdbcTemplate jdbc;

    public JdbcRespuestas(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<List<Trozo>> buscar(Coleccion c, String clave) {
        return jdbc.queryForList("select trozos::text from respuestas where coleccion = ? and clave = ?",
                String.class, c.name(), clave).stream().findFirst().map(this::leer);
    }

    @Override
    public void guardar(Coleccion c, String clave, List<Trozo> trozos) {
        List<Map<String, Object>> filas = trozos.stream().map(t -> switch (t) {
            case Trozo.Texto x -> Map.<String, Object>of("texto", Objects.toString(x.texto(), ""));
            case Trozo.Cita x -> Map.<String, Object>of("fuente", x.fuente(), "citado", Objects.toString(x.citado(), ""));
        }).toList();
        try {
            jdbc.update("insert into respuestas (coleccion, clave, trozos) values (?, ?, ?::jsonb) on conflict do nothing",
                    c.name(), clave, json.writeValueAsString(filas));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<Trozo> leer(String texto) {
        try {
            List<Trozo> trozos = new ArrayList<>();
            for (JsonNode n : json.readTree(texto)) {
                trozos.add(n.has("texto") ? new Trozo.Texto(n.get("texto").asText())
                        : new Trozo.Cita(n.get("fuente").asInt(), n.get("citado").asText()));
            }
            return trozos;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}

package br.puc.pokedex.controller;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.puc.pokedex.exception.BadRequestException;
import br.puc.pokedex.exception.ConflictException;
import br.puc.pokedex.exception.NotFoundException;
import br.puc.pokedex.model.PageResponse;
import br.puc.pokedex.model.Pokemon;
import br.puc.pokedex.model.Stats;
import br.puc.pokedex.model.TypeRef;
import br.puc.pokedex.service.PokemonService;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PokemonController.class)
class PokemonControllerTest {

    private static final String VALID_BODY = """
            {
              "name": "Pikachu",
              "stats": {"hp": 35, "attack": 55, "defense": 40, "specialAttack": 50, "specialDefense": 50, "speed": 90},
              "types": [{"id": 13, "name": "Electric"}]
            }
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PokemonService service;

    private static Pokemon pikachu() {
        return new Pokemon(25, "Pikachu", new Stats(35, 55, 40, 50, 50, 90), List.of(new TypeRef(13, "Electric")));
    }

    // ---- GET ----

    @Test
    void listaRetorna200ComAPagina() throws Exception {
        when(service.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(pikachu()), 0, 20, 1, 1));

        mvc.perform(get("/api/pokemons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Pikachu"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void listaSemParametrosUsaPaginaPadrao() throws Exception {
        when(service.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/api/pokemons")).andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(service).search(isNull(), isNull(), isNull(), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(20, pageable.getValue().getPageSize());
        assertEquals(Sort.by("id"), pageable.getValue().getSort());
    }

    @Test
    void listaRepassaPaginaOrdenacaoEFiltros() throws Exception {
        when(service.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 1, 5, 0, 0));

        mvc.perform(get("/api/pokemons")
                        .param("page", "1")
                        .param("size", "5")
                        .param("sort", "hp,desc")
                        .param("name", "pika")
                        .param("type", "Electric")
                        .param("ids", "25,26"))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(service).search(eq("pika"), eq("Electric"), eq(List.of(25, 26)), pageable.capture());
        assertEquals(1, pageable.getValue().getPageNumber());
        assertEquals(5, pageable.getValue().getPageSize());
        assertEquals(Sort.by(Sort.Direction.DESC, "hp"), pageable.getValue().getSort());
    }

    @Test
    void tamanhoDePaginaAcimaDoLimiteEReduzidoPara200() throws Exception {
        when(service.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 200, 0, 0));

        mvc.perform(get("/api/pokemons").param("size", "1000")).andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(service).search(any(), any(), any(), pageable.capture());
        assertEquals(200, pageable.getValue().getPageSize());
    }

    @Test
    void ordenacaoInvalidaRetorna400() throws Exception {
        when(service.search(any(), any(), any(), any(Pageable.class)))
                .thenThrow(new BadRequestException("Não é possível ordenar por 'foo'"));

        mvc.perform(get("/api/pokemons").param("sort", "foo"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Não é possível ordenar por 'foo'"));
    }

    @Test
    void idsComValorNaoNumericoRetorna400() throws Exception {
        mvc.perform(get("/api/pokemons").param("ids", "1,x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("ids")));

        verifyNoInteractions(service);
    }

    @Test
    void buscaPorIdRetorna200() throws Exception {
        when(service.findById(25)).thenReturn(pikachu());

        mvc.perform(get("/api/pokemons/25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(25))
                .andExpect(jsonPath("$.stats.speed").value(90))
                .andExpect(jsonPath("$.types[0].name").value("Electric"));
    }

    @Test
    void buscaPorIdInexistenteRetorna404() throws Exception {
        when(service.findById(999)).thenThrow(new NotFoundException("Pokémon #999 não encontrado"));

        mvc.perform(get("/api/pokemons/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Pokémon #999 não encontrado"));
    }

    // ---- POST ----

    @Test
    void cadastroValidoRetorna201ComLocation() throws Exception {
        when(service.create(any(Pokemon.class))).thenReturn(pikachu());

        mvc.perform(post("/api/pokemons").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/pokemons/25"))
                .andExpect(jsonPath("$.id").value(25));
    }

    @Test
    void cadastroComIdRepetidoRetorna409() throws Exception {
        when(service.create(any(Pokemon.class))).thenThrow(new ConflictException("Já existe um Pokémon com o id 25"));

        mvc.perform(post("/api/pokemons").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Já existe um Pokémon com o id 25"));
    }

    private static final String STATS_OK =
            "{\"hp\": 35, \"attack\": 55, \"defense\": 40, \"specialAttack\": 50, \"specialDefense\": 50, \"speed\": 90}";

    static Stream<Arguments> corposInvalidos() {
        return Stream.of(
                Arguments.of("nome em branco",
                        "{\"name\": \" \", \"stats\": " + STATS_OK + ", \"types\": []}"),
                Arguments.of("nome com mais de 30 caracteres",
                        "{\"name\": \"Um nome comprido demais para a Pokédex\", \"stats\": " + STATS_OK + ", \"types\": []}"),
                Arguments.of("sem atributos",
                        "{\"name\": \"Pikachu\", \"types\": []}"),
                Arguments.of("hp abaixo de 1",
                        "{\"name\": \"Pikachu\", \"stats\": " + STATS_OK.replace("\"hp\": 35", "\"hp\": 0") + ", \"types\": []}"),
                Arguments.of("speed acima de 255",
                        "{\"name\": \"Pikachu\", \"stats\": " + STATS_OK.replace("\"speed\": 90", "\"speed\": 256") + ", \"types\": []}"),
                Arguments.of("sem tipos",
                        "{\"name\": \"Pikachu\", \"stats\": " + STATS_OK + "}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("corposInvalidos")
    void cadastroInvalidoRetorna400SemChamarOService(String caso, String body) throws Exception {
        mvc.perform(post("/api/pokemons").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty());

        verifyNoInteractions(service);
    }

    @Test
    void mensagemDeValidacaoIndicaOCampo() throws Exception {
        String body = VALID_BODY.replace("\"hp\": 35", "\"hp\": 0");

        mvc.perform(post("/api/pokemons").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("stats.hp")));
    }

    // ---- PUT ----

    @Test
    void atualizacaoRetorna200() throws Exception {
        when(service.update(eq(25), any(Pokemon.class))).thenReturn(pikachu());

        mvc.perform(put("/api/pokemons/25").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Pikachu"));
    }

    @Test
    void atualizacaoDeInexistenteRetorna404() throws Exception {
        when(service.update(eq(999), any(Pokemon.class))).thenThrow(new NotFoundException("Pokémon #999 não encontrado"));

        mvc.perform(put("/api/pokemons/999").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void atualizacaoInvalidaRetorna400() throws Exception {
        String body = VALID_BODY.replace("\"Pikachu\"", "\"\"");

        mvc.perform(put("/api/pokemons/25").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    // ---- DELETE ----

    @Test
    void remocaoRetorna204() throws Exception {
        mvc.perform(delete("/api/pokemons/25"))
                .andExpect(status().isNoContent());

        verify(service).delete(25);
    }

    @Test
    void remocaoDeInexistenteRetorna404() throws Exception {
        doThrow(new NotFoundException("Pokémon #999 não encontrado")).when(service).delete(999);

        mvc.perform(delete("/api/pokemons/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Pokémon #999 não encontrado"));
    }
}

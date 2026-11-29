package br.puc.pokedex.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.puc.pokedex.model.PageResponse;
import br.puc.pokedex.model.Pokemon;
import br.puc.pokedex.model.Stats;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.mongo.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * Roda a busca paginada contra um MongoDB de verdade (embutido) com os 151 Pokémon do seed
 * e confere o resultado com a mesma regra calculada em Java.
 */
@DataMongoTest(properties = "de.flapdoodle.mongodb.embedded.version=8.0.4")
@Import(PokemonService.class)
class PokemonSearchIntegrationTest {

    private static List<Pokemon> seed;

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private PokemonService service;

    @BeforeEach
    void populaOBanco() throws Exception {
        if (seed == null) {
            try (InputStream in = new ClassPathResource("seed/pokemons.json").getInputStream()) {
                seed = new ObjectMapper().readValue(in, new TypeReference<>() { });
            }
        }
        mongo.dropCollection(Pokemon.class);
        mongo.insertAll(seed);
    }

    private PageResponse<Pokemon> search(String name, String type, List<Integer> ids, PageRequest page) {
        return service.search(name, type, ids, page);
    }

    private static List<Integer> idsOf(PageResponse<Pokemon> page) {
        return page.content().stream().map(Pokemon::id).toList();
    }

    private static int total(Pokemon p) {
        Stats s = p.stats();
        return s.hp() + s.attack() + s.defense() + s.specialAttack() + s.specialDefense() + s.speed();
    }

    // ---- paginação ----

    @Test
    void primeiraPaginaPadrao() {
        PageResponse<Pokemon> page = search(null, null, null, PageRequest.of(0, 20, Sort.by("id")));

        assertEquals(151, page.totalElements());
        assertEquals(8, page.totalPages());
        assertEquals(0, page.page());
        assertEquals(20, page.size());
        assertEquals(Stream.iterate(1, i -> i + 1).limit(20).toList(), idsOf(page));
    }

    @Test
    void ultimaPaginaVemIncompleta() {
        PageResponse<Pokemon> page = search(null, null, null, PageRequest.of(7, 20, Sort.by("id")));

        assertEquals(11, page.content().size());
        assertEquals(141, page.content().get(0).id());
        assertEquals(151, page.content().get(10).id());
    }

    @Test
    void paginaAlemDoFimVemVazia() {
        PageResponse<Pokemon> page = search(null, null, null, PageRequest.of(50, 20));

        assertTrue(page.content().isEmpty());
        assertEquals(151, page.totalElements());
    }

    @Test
    void paginasNaoRepetemNemPulamPokemon() {
        Sort byAttack = Sort.by(Sort.Direction.DESC, "attack");
        List<Integer> juntando = Stream.iterate(0, i -> i + 1).limit(16)
                .flatMap(i -> idsOf(search(null, null, null, PageRequest.of(i, 10, byAttack))).stream())
                .toList();

        assertEquals(151, juntando.size());
        assertEquals(151, juntando.stream().distinct().count());
    }

    // ---- ordenação (mesma regra do sortPokemons do front: empate decidido pelo número) ----

    static Stream<Arguments> ordenacoesNumericas() {
        Stream<Arguments> stats = Stream.of(
                Arguments.of("id", (ToIntFunction<Pokemon>) Pokemon::id),
                Arguments.of("hp", (ToIntFunction<Pokemon>) p -> p.stats().hp()),
                Arguments.of("attack", (ToIntFunction<Pokemon>) p -> p.stats().attack()),
                Arguments.of("defense", (ToIntFunction<Pokemon>) p -> p.stats().defense()),
                Arguments.of("specialAttack", (ToIntFunction<Pokemon>) p -> p.stats().specialAttack()),
                Arguments.of("specialDefense", (ToIntFunction<Pokemon>) p -> p.stats().specialDefense()),
                Arguments.of("speed", (ToIntFunction<Pokemon>) p -> p.stats().speed()),
                Arguments.of("total", (ToIntFunction<Pokemon>) PokemonSearchIntegrationTest::total));
        return stats.flatMap(a -> Stream.of(Sort.Direction.ASC, Sort.Direction.DESC)
                .map(dir -> Arguments.of(a.get()[0], a.get()[1], dir)));
    }

    @ParameterizedTest(name = "{0} {2}")
    @MethodSource("ordenacoesNumericas")
    void ordenaComoOFront(String campo, ToIntFunction<Pokemon> valor, Sort.Direction direcao) {
        Comparator<Pokemon> asc = Comparator.comparingInt(valor).thenComparingInt(Pokemon::id);
        List<Integer> esperado = seed.stream()
                .sorted(direcao.isAscending() ? asc : asc.reversed())
                .map(Pokemon::id)
                .toList();

        PageResponse<Pokemon> page = search(null, null, null, PageRequest.of(0, 200, Sort.by(direcao, campo)));

        assertEquals(esperado, idsOf(page));
    }

    @Test
    void ordenaPorNomeEmOrdemAlfabetica() {
        List<Pokemon> asc = search(null, null, null, PageRequest.of(0, 200, Sort.by("name"))).content();
        List<Pokemon> desc = search(null, null, null, PageRequest.of(0, 200, Sort.by(Sort.Direction.DESC, "name"))).content();

        assertEquals("Abra", asc.get(0).name());
        assertEquals("Zubat", asc.get(150).name());
        assertEquals("Zubat", desc.get(0).name());
    }

    // ---- filtros ----

    @Test
    void buscaPorParteDoNomeSemDiferenciarMaiusculas() {
        assertEquals(List.of(25), idsOf(search("PIKA", null, null, PageRequest.of(0, 20))));
    }

    @Test
    void buscaPorNomeComCaracteresEspeciaisNaoQuebraARegex() {
        assertEquals(List.of(83), idsOf(search("farfetch'd", null, null, PageRequest.of(0, 20))));
        assertEquals(List.of(122), idsOf(search("mr. mime", null, null, PageRequest.of(0, 20))));
        assertTrue(search("(", null, null, PageRequest.of(0, 20)).content().isEmpty());
    }

    static Stream<Arguments> buscasPorNumero() {
        return Stream.of(
                Arguments.of("25", 1L),
                Arguments.of("025", 1L),
                Arguments.of("#25", 1L),
                Arguments.of("1", 63L),   // 1, 10–19 e 100–151
                Arguments.of("15", 3L),   // 15, 150 e 151
                Arguments.of("0", 99L),   // 001 a 099
                Arguments.of("00", 9L),   // 001 a 009
                Arguments.of("000", 0L));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @MethodSource("buscasPorNumero")
    void buscaPorNumeroIgualAoFront(String termo, long esperado) {
        String numero = termo.replaceFirst("^#", "");
        String semZeros = String.valueOf(Integer.parseInt(numero));
        // regra do matchesQuery (utils/filters.js): começa com o número OU o número com 3 dígitos começa com o termo
        long calculado = seed.stream()
                .filter(p -> String.valueOf(p.id()).startsWith(semZeros) || String.format("%03d", p.id()).startsWith(numero))
                .count();
        assertEquals(esperado, calculado);

        assertEquals(esperado, search(termo, null, null, PageRequest.of(0, 200)).totalElements());
    }

    @Test
    void filtraPorTipoSemDiferenciarMaiusculas() {
        long esperado = seed.stream().filter(p -> p.types().stream().anyMatch(t -> t.name().equals("Fire"))).count();

        PageResponse<Pokemon> page = search(null, "fire", null, PageRequest.of(0, 200));

        assertEquals(esperado, page.totalElements());
        assertTrue(page.content().stream().allMatch(p -> p.types().stream().anyMatch(t -> t.name().equals("Fire"))));
    }

    @Test
    void filtraPokemonSemTipo() {
        long esperado = seed.stream().filter(p -> p.types().isEmpty()).count();

        PageResponse<Pokemon> page = search(null, "Typeless", null, PageRequest.of(0, 200));

        assertTrue(esperado > 0);
        assertEquals(esperado, page.totalElements());
    }

    @Test
    void filtraPorListaDeIds() {
        assertEquals(List.of(1, 4, 7), idsOf(search(null, null, List.of(7, 1, 4), PageRequest.of(0, 20, Sort.by("id")))));
        assertEquals(0, search(null, null, List.of(), PageRequest.of(0, 20)).totalElements());
    }

    @Test
    void combinaFiltrosEOrdenacao() {
        PageResponse<Pokemon> page = search("saur", "grass", List.of(1, 2, 3, 4), PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id")));

        assertEquals(List.of(3, 2, 1), idsOf(page));
    }
}

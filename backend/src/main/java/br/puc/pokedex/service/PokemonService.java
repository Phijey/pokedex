package br.puc.pokedex.service;

import br.puc.pokedex.exception.BadRequestException;
import br.puc.pokedex.exception.ConflictException;
import br.puc.pokedex.exception.NotFoundException;
import br.puc.pokedex.model.PageResponse;
import br.puc.pokedex.model.Pokemon;
import br.puc.pokedex.repository.PokemonRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.bson.Document;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.aggregation.AggregationOptions;
import org.springframework.data.mongodb.core.aggregation.ArithmeticOperators;
import org.springframework.data.mongodb.core.aggregation.ConvertOperators;
import org.springframework.data.mongodb.core.query.Collation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Service;

@Service
public class PokemonService {

    /** Campos aceitos em {@code ?sort=} e o caminho correspondente no documento. */
    static final Map<String, String> SORT_FIELDS = new LinkedHashMap<>();

    static {
        SORT_FIELDS.put("id", "_id");
        SORT_FIELDS.put("name", "name");
        SORT_FIELDS.put("hp", "stats.hp");
        SORT_FIELDS.put("attack", "stats.attack");
        SORT_FIELDS.put("defense", "stats.defense");
        SORT_FIELDS.put("specialAttack", "stats.specialAttack");
        SORT_FIELDS.put("specialDefense", "stats.specialDefense");
        SORT_FIELDS.put("speed", "stats.speed");
        SORT_FIELDS.put("total", "total");
    }

    /** Ordena nomes como um dicionário (maiúsculas e minúsculas juntas), igual ao localeCompare do front. */
    private static final AggregationOptions OPTIONS =
            AggregationOptions.builder().collation(Collation.of("en")).build();

    private final PokemonRepository repository;
    private final MongoTemplate mongo;

    public PokemonService(PokemonRepository repository, MongoTemplate mongo) {
        this.repository = repository;
        this.mongo = mongo;
    }

    /**
     * Busca paginada com filtros opcionais.
     *
     * @param name     parte do nome; se for só número, busca pelo início do número da Pokédex ("25", "#025")
     * @param type     nome do tipo ({@code Typeless} = Pokémon sem tipo)
     * @param ids      restringe a estes números (usado pelos filtros de favoritos e anotações do front)
     * @param pageable página, tamanho e ordenação; veja {@link #SORT_FIELDS}
     */
    public PageResponse<Pokemon> search(String name, String type, List<Integer> ids, Pageable pageable) {
        Sort sort = toMongoSort(pageable.getSort());
        Criteria criteria = buildCriteria(name, type, ids);
        String collection = mongo.getCollectionName(Pokemon.class);

        Aggregation pageQuery = Aggregation.newAggregation(
                        computedFields(),
                        Aggregation.match(criteria),
                        Aggregation.sort(sort),
                        Aggregation.skip(pageable.getOffset()),
                        Aggregation.limit(pageable.getPageSize()))
                .withOptions(OPTIONS);
        List<Pokemon> content = mongo.aggregate(pageQuery, collection, Pokemon.class).getMappedResults();

        Aggregation countQuery = Aggregation.newAggregation(
                computedFields(),
                Aggregation.match(criteria),
                Aggregation.count().as("count"));
        Document count = mongo.aggregate(countQuery, collection, Document.class).getUniqueMappedResult();
        long total = count == null ? 0 : ((Number) count.get("count")).longValue();

        return PageResponse.of(content, pageable, total);
    }

    public Pokemon findById(int id) {
        return repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Pokémon #" + id + " não encontrado"));
    }

    /** Se o corpo não trouxer id, usa o próximo número livre da Pokédex. */
    public Pokemon create(Pokemon pokemon) {
        int id = pokemon.id() != null ? pokemon.id() : nextId();
        if (repository.existsById(id)) {
            throw new ConflictException("Já existe um Pokémon com o id " + id);
        }
        return repository.save(pokemon.withId(id));
    }

    /** O id da URL sempre prevalece sobre o do corpo da requisição. */
    public Pokemon update(int id, Pokemon pokemon) {
        if (!repository.existsById(id)) {
            throw new NotFoundException("Pokémon #" + id + " não encontrado");
        }
        return repository.save(pokemon.withId(id));
    }

    public void delete(int id) {
        if (!repository.existsById(id)) {
            throw new NotFoundException("Pokémon #" + id + " não encontrado");
        }
        repository.deleteById(id);
    }

    private int nextId() {
        return repository.findTopByOrderByIdDesc().map(p -> p.id() + 1).orElse(1);
    }

    // ---- busca paginada ----

    /** {@code total} (soma dos atributos) e {@code idStr} (número como texto, para a busca por prefixo). */
    private static AggregationOperation computedFields() {
        return Aggregation.addFields()
                .addFieldWithValue("total", ArithmeticOperators.Add.valueOf("stats.hp")
                        .add("stats.attack")
                        .add("stats.defense")
                        .add("stats.specialAttack")
                        .add("stats.specialDefense")
                        .add("stats.speed"))
                .addFieldWithValue("idStr", ConvertOperators.valueOf("_id").convertToString())
                .build();
    }

    /**
     * Converte a ordenação pedida na URL para os campos do documento. Sempre desempata
     * pelo número, na mesma direção do primeiro critério, para a paginação ser estável.
     */
    static Sort toMongoSort(Sort requested) {
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order order : requested) {
            String field = SORT_FIELDS.get(order.getProperty());
            if (field == null) {
                throw new BadRequestException("Não é possível ordenar por '" + order.getProperty()
                        + "'. Use: " + String.join(", ", SORT_FIELDS.keySet()));
            }
            orders.add(new Sort.Order(order.getDirection(), field));
        }
        if (orders.stream().noneMatch(o -> o.getProperty().equals("_id"))) {
            Sort.Direction direction = orders.isEmpty() ? Sort.Direction.ASC : orders.get(0).getDirection();
            orders.add(new Sort.Order(direction, "_id"));
        }
        return Sort.by(orders);
    }

    static Criteria buildCriteria(String name, String type, List<Integer> ids) {
        List<Criteria> filters = new ArrayList<>();

        if (name != null && !name.isBlank()) {
            filters.add(nameCriteria(name.trim()));
        }
        if (type != null && !type.isBlank()) {
            filters.add(type.trim().equalsIgnoreCase("Typeless")
                    ? Criteria.where("types").size(0)
                    : Criteria.where("types.name").regex("^" + Pattern.quote(type.trim()) + "$", "i"));
        }
        if (ids != null) {
            filters.add(Criteria.where("_id").in(ids));
        }

        if (filters.isEmpty()) {
            return new Criteria();
        }
        return filters.size() == 1 ? filters.get(0) : new Criteria().andOperator(filters);
    }

    /**
     * Texto: parte do nome, sem diferenciar maiúsculas. Número ("25", "#025"): início do número
     * da Pokédex, ignorando zeros à esquerda. Só zeros ("0", "00") segue o número com 3 dígitos
     * do caderno: "0" = 1 a 99, "00" = 1 a 9.
     */
    private static Criteria nameCriteria(String term) {
        String digits = term.replaceFirst("^#\\s*", "");
        if (!digits.matches("\\d+")) {
            return Criteria.where("name").regex(Pattern.quote(term), "i");
        }
        String number = digits.replaceFirst("^0+", "");
        if (number.isEmpty()) {
            int zeros = digits.length();
            return zeros >= 3 ? Criteria.where("_id").in(List.of()) : Criteria.where("_id").lt((int) Math.pow(10, 3 - zeros));
        }
        return Criteria.where("idStr").regex("^" + number);
    }
}

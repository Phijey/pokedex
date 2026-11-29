package br.puc.pokedex.repository;

import br.puc.pokedex.model.Pokemon;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** A busca paginada com filtros fica no PokemonService (agregação via MongoTemplate). */
public interface PokemonRepository extends MongoRepository<Pokemon, Integer> {

    Optional<Pokemon> findTopByOrderByIdDesc();
}

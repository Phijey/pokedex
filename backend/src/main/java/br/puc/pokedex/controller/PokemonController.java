package br.puc.pokedex.controller;

import br.puc.pokedex.model.PageResponse;
import br.puc.pokedex.model.Pokemon;
import br.puc.pokedex.service.PokemonService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pokemons")
public class PokemonController {

    private final PokemonService service;

    public PokemonController(PokemonService service) {
        this.service = service;
    }

    /**
     * Lista paginada: {@code ?page=0&size=20&sort=hp,desc}. Filtros opcionais: {@code name}
     * (nome ou número), {@code type} e {@code ids} (ex.: {@code ids=1,4,7}).
     */
    @GetMapping
    public PageResponse<Pokemon> list(@RequestParam(required = false) String name,
                                      @RequestParam(required = false) String type,
                                      @RequestParam(required = false) List<Integer> ids,
                                      @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return service.search(name, type, ids, pageable);
    }

    @GetMapping("/{id}")
    public Pokemon get(@PathVariable int id) {
        return service.findById(id);
    }

    @PostMapping
    public ResponseEntity<Pokemon> create(@Valid @RequestBody Pokemon pokemon) {
        Pokemon saved = service.create(pokemon);
        return ResponseEntity.created(URI.create("/api/pokemons/" + saved.id())).body(saved);
    }

    @PutMapping("/{id}")
    public Pokemon update(@PathVariable int id, @Valid @RequestBody Pokemon pokemon) {
        return service.update(id, pokemon);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}

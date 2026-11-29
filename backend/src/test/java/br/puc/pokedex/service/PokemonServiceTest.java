package br.puc.pokedex.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.puc.pokedex.exception.BadRequestException;
import br.puc.pokedex.exception.ConflictException;
import br.puc.pokedex.exception.NotFoundException;
import br.puc.pokedex.model.Pokemon;
import br.puc.pokedex.model.Stats;
import br.puc.pokedex.model.TypeRef;
import br.puc.pokedex.repository.PokemonRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;

@ExtendWith(MockitoExtension.class)
class PokemonServiceTest {

    @Mock
    private PokemonRepository repository;

    @Mock
    private MongoTemplate mongo;

    @InjectMocks
    private PokemonService service;

    private static Pokemon pokemon(Integer id, String name) {
        return new Pokemon(id, name, new Stats(35, 55, 40, 50, 50, 90), List.of(new TypeRef(13, "Electric")));
    }

    /** Faz o save devolver exatamente o que recebeu, como o MongoDB faria. */
    private void saveReturnsArgument() {
        when(repository.save(any(Pokemon.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ---- findById ----

    @Test
    void findByIdRetornaOPokemonQuandoExiste() {
        Pokemon pikachu = pokemon(25, "Pikachu");
        when(repository.findById(25)).thenReturn(Optional.of(pikachu));

        assertSame(pikachu, service.findById(25));
    }

    @Test
    void findByIdLancaNotFoundQuandoNaoExiste() {
        when(repository.findById(999)).thenReturn(Optional.empty());

        NotFoundException ex = assertThrows(NotFoundException.class, () -> service.findById(999));
        assertEquals("Pokémon #999 não encontrado", ex.getMessage());
    }

    // ---- create ----

    @Test
    void createComIdLivreSalvaComEsseId() {
        when(repository.existsById(152)).thenReturn(false);
        saveReturnsArgument();

        Pokemon saved = service.create(pokemon(152, "Chikorita"));

        assertEquals(152, saved.id());
        assertEquals("Chikorita", saved.name());
    }

    @Test
    void createSemIdUsaOProximoNumeroLivre() {
        when(repository.findTopByOrderByIdDesc()).thenReturn(Optional.of(pokemon(151, "Mew")));
        when(repository.existsById(152)).thenReturn(false);
        saveReturnsArgument();

        Pokemon saved = service.create(pokemon(null, "Chikorita"));

        assertEquals(152, saved.id());
    }

    @Test
    void createSemIdEColecaoVaziaComecaNoUm() {
        when(repository.findTopByOrderByIdDesc()).thenReturn(Optional.empty());
        when(repository.existsById(1)).thenReturn(false);
        saveReturnsArgument();

        Pokemon saved = service.create(pokemon(null, "Bulbasaur"));

        assertEquals(1, saved.id());
    }

    @Test
    void createComIdExistenteLancaConflictESemSalvar() {
        when(repository.existsById(25)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> service.create(pokemon(25, "Pikachu")));

        assertEquals("Já existe um Pokémon com o id 25", ex.getMessage());
        verify(repository, never()).save(any());
    }

    // ---- update ----

    @Test
    void updateUsaOIdDaUrlMesmoQueOCorpoTragaOutro() {
        when(repository.existsById(25)).thenReturn(true);
        saveReturnsArgument();

        Pokemon saved = service.update(25, pokemon(26, "Pikachu Editado"));

        ArgumentCaptor<Pokemon> captor = ArgumentCaptor.forClass(Pokemon.class);
        verify(repository).save(captor.capture());
        assertEquals(25, captor.getValue().id());
        assertEquals("Pikachu Editado", saved.name());
    }

    @Test
    void updateDeInexistenteLancaNotFoundESemSalvar() {
        when(repository.existsById(999)).thenReturn(false);

        assertThrows(NotFoundException.class, () -> service.update(999, pokemon(999, "Missingno")));
        verify(repository, never()).save(any());
    }

    // ---- delete ----

    @Test
    void deleteRemoveQuandoExiste() {
        when(repository.existsById(25)).thenReturn(true);

        service.delete(25);

        verify(repository).deleteById(25);
    }

    @Test
    void deleteDeInexistenteLancaNotFoundESemRemover() {
        when(repository.existsById(999)).thenReturn(false);

        assertThrows(NotFoundException.class, () -> service.delete(999));
        verify(repository, never()).deleteById(any());
    }

    // ---- ordenação da busca paginada ----

    @Test
    void ordenacaoPorAtributoApontaParaOCampoDeStatsEDesempataPeloNumero() {
        Sort sort = PokemonService.toMongoSort(Sort.by(Sort.Direction.DESC, "hp"));

        assertEquals(Sort.by(Sort.Order.desc("stats.hp"), Sort.Order.desc("_id")), sort);
    }

    @Test
    void ordenacaoPorNumeroNaoDuplicaODesempate() {
        assertEquals(Sort.by(Sort.Order.asc("_id")), PokemonService.toMongoSort(Sort.by("id")));
    }

    @Test
    void semOrdenacaoUsaONumeroCrescente() {
        assertEquals(Sort.by(Sort.Order.asc("_id")), PokemonService.toMongoSort(Sort.unsorted()));
    }

    @Test
    void todosOsCamposDeOrdenacaoDoFrontSaoAceitos() {
        for (String campo : List.of("id", "name", "hp", "attack", "defense", "specialAttack", "specialDefense", "speed", "total")) {
            PokemonService.toMongoSort(Sort.by(campo));
        }
    }

    @Test
    void ordenacaoPorCampoDesconhecidoLancaBadRequestSemConsultarOBanco() {
        PageRequest pageable = PageRequest.of(0, 20, Sort.by("stats.hp"));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> service.search(null, null, null, pageable));

        assertTrue(ex.getMessage().contains("'stats.hp'"));
        verifyNoInteractions(mongo);
    }
}

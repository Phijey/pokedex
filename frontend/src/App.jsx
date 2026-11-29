import { useMemo, useState } from 'react'
import { usePokedexData } from './hooks/usePokedexData'
import ApiStatus from './components/ApiStatus'
import PokemonForm from './components/PokemonForm'
import Header from './components/Header'
import SearchBar from './components/SearchBar'
import TypeFilter from './components/TypeFilter'
import SortSelect from './components/SortSelect'
import PokemonList from './components/PokemonList'
import PokemonDetails from './components/PokemonDetails'
import Trainers from './components/Trainers'
import KantoMap from './components/KantoMap'
import ExpeditionTeam from './components/ExpeditionTeam'
import CompareTray from './components/CompareTray'
import CompareModal from './components/CompareModal'
import ThemeToggle from './components/ThemeToggle'
import PencilCursor from './components/PencilCursor'
import { useFavorites } from './hooks/useFavorites'
import { useTheme } from './hooks/useTheme'
import { useNotes } from './hooks/useNotes'
import { useTeam } from './hooks/useTeam'
import { usePokemonPages } from './hooks/usePokemonPages'
import { toSearchTerm } from './utils/filters'
import './css/App.css'

function PokedexApp({ data, onCreate, onUpdate, onDelete }) {
  const pokemonById = useMemo(() => new Map(data.pokemon.map((p) => [p.id, p])), [data.pokemon])

  // Apenas os tipos que aparecem em pelo menos um Pokémon
  const availableTypes = useMemo(
    () =>
      data.types.filter((type) =>
        data.pokemon.some((p) => (type.name === 'Typeless' ? p.types.length === 0 : p.types.some((t) => t.id === type.id))),
      ),
    [data.types, data.pokemon],
  )

  // Treinadores que possuem determinado Pokémon
  function getOwners(pokemonId) {
    return data.trainers.filter((t) => t.pokemonIds.includes(pokemonId))
  }

  const [view, setView] = useState('pokedex')
  const [trainerFilter, setTrainerFilter] = useState('')
  const [query, setQuery] = useState('')
  const [selectedType, setSelectedType] = useState('all')
  const [sortBy, setSortBy] = useState('id')
  const [direction, setDirection] = useState('asc')
  const [onlyFavorites, setOnlyFavorites] = useState(false)
  const [onlyWithNotes, setOnlyWithNotes] = useState(false)
  const [selectedId, setSelectedId] = useState(null)
  // null = formulário fechado; { pokemon: null } = novo cadastro; { pokemon } = edição
  const [form, setForm] = useState(null)
  const [compareIds, setCompareIds] = useState([])
  const [comparing, setComparing] = useState(false)
  const { favorites, toggleFavorite } = useFavorites()
  const { theme, toggleTheme } = useTheme()
  const { notes, saveNote } = useNotes()
  const { teamIds, toggleTeam, clearTeam, randomizeTeam } = useTeam()

  const notesCount = Object.keys(notes).length

  const tabs = useMemo(
    () => [
      { id: 'pokedex', label: 'Espécimes', icon: '❦' },
      { id: 'team', label: teamIds.length > 0 ? `Equipe (${teamIds.length})` : 'Equipe', icon: '⚑' },
      { id: 'trainers', label: 'Treinadores', icon: '✦' },
      { id: 'map', label: 'Mapa', icon: '⌖' },
    ],
    [teamIds.length],
  )

  // Favoritos e anotações ficam no navegador: viram uma lista de números enviada à API
  const restrictIds = useMemo(() => {
    if (!onlyFavorites && !onlyWithNotes) return null
    const withNotes = Object.keys(notes).filter((id) => notes[id]).map(Number)
    if (onlyFavorites && onlyWithNotes) return favorites.filter((id) => withNotes.includes(id))
    return onlyFavorites ? favorites : withNotes
  }, [onlyFavorites, onlyWithNotes, favorites, notes])

  // Lista exibida: filtrada, ordenada e paginada pela API ("carregar mais").
  // `data.pokemon` só muda após cadastro/edição/exclusão, o que recarrega as páginas abertas.
  const pages = usePokemonPages({
    query: toSearchTerm(query),
    type: selectedType,
    sortBy,
    direction,
    ids: restrictIds,
    version: data.pokemon,
  })
  const visible = pages.items

  const selected = pokemonById.get(selectedId)
  const owners = selected ? getOwners(selected.id) : []
  const comparePokemons = compareIds.map((id) => pokemonById.get(id))

  // Navegação anterior/próximo dentro da lista atualmente exibida
  const navList = visible.some((p) => p.id === selectedId) ? visible : data.pokemon
  const position = navList.findIndex((p) => p.id === selectedId)
  const prev = position > 0 ? navList[position - 1] : null
  const next = position >= 0 && position < navList.length - 1 ? navList[position + 1] : null

  async function handleSubmitForm(payload) {
    if (form.pokemon) {
      await onUpdate(form.pokemon.id, payload)
    } else {
      const created = await onCreate(payload)
      setSelectedId(created.id)
    }
    setForm(null)
  }

  async function handleDelete() {
    if (!selected) return
    if (!window.confirm(`Excluir ${selected.name} (nº ${selected.id}) do caderno? Esta ação não pode ser desfeita.`)) return
    try {
      await onDelete(selected.id)
    } catch (err) {
      window.alert(err.message)
      return
    }
    // remove o espécime excluído das listas locais (favoritos e equipe)
    if (favorites.includes(selected.id)) toggleFavorite(selected.id)
    if (teamIds.includes(selected.id)) toggleTeam(selected.id)
    setCompareIds((current) => current.filter((id) => id !== selected.id))
    setSelectedId(null)
  }

  function resetFilters() {
    setQuery('')
    setSelectedType('all')
    setOnlyFavorites(false)
    setOnlyWithNotes(false)
  }

  // Sorteia entre todos os Pokémon que atendem aos filtros, inclusive os ainda não carregados
  async function openRandom() {
    let random = null
    try {
      random = await pages.pickRandom()
    } catch {
      // sem resposta da API: sorteia entre os que já estão na tela
    }
    if (!random) {
      const pool = visible.length > 0 ? visible : data.pokemon
      random = pool[Math.floor(Math.random() * pool.length)]
    }
    if (random) setSelectedId(random.id)
  }

  function toggleCompare(id) {
    setCompareIds((current) => {
      if (current.includes(id)) return current.filter((item) => item !== id)
      return [...current, id].slice(-2)
    })
  }

  function handleSelectTrainer(trainerName) {
    setSelectedId(null)
    setTrainerFilter(trainerName)
    setView('trainers')
  }

  function handleViewChange(nextView) {
    if (nextView !== 'trainers') setTrainerFilter('')
    setView(nextView)
  }

  return (
    <div className="app">
      <Header tabs={tabs} view={view} onViewChange={handleViewChange} total={data.pokemon.length}>
        <ThemeToggle theme={theme} onToggle={toggleTheme} />
      </Header>

      {view === 'map' ? (
        <main>
          <KantoMap trainers={data.trainers} pokemonById={pokemonById} onSelectPokemon={setSelectedId} />
        </main>
      ) : view === 'trainers' ? (
        <main>
          <Trainers
            key={trainerFilter}
            trainers={data.trainers}
            pokemonById={pokemonById}
            onSelectPokemon={setSelectedId}
            initialQuery={trainerFilter}
          />
        </main>
      ) : view === 'team' ? (
        <main>
          <ExpeditionTeam
            teamIds={teamIds}
            pokemonById={pokemonById}
            allPokemon={data.pokemon}
            onSelectPokemon={setSelectedId}
            onRemove={toggleTeam}
            onClear={clearTeam}
            onRandomize={randomizeTeam}
            onExplore={() => setView('pokedex')}
          />
        </main>
      ) : (
        <main>
          <div className="toolbar">
            <SearchBar value={query} onChange={setQuery} />
            <SortSelect sortBy={sortBy} direction={direction} onSortChange={setSortBy} onDirectionChange={setDirection} />
            <div className="toolbar__actions">
              <button
                type="button"
                className={`btn ${onlyFavorites ? 'btn--on' : ''}`}
                onClick={() => setOnlyFavorites((value) => !value)}
                aria-pressed={onlyFavorites}
              >
                ★ Favoritos {favorites.length > 0 && `(${favorites.length})`}
              </button>
              <button
                type="button"
                className={`btn ${onlyWithNotes ? 'btn--on' : ''}`}
                onClick={() => setOnlyWithNotes((value) => !value)}
                aria-pressed={onlyWithNotes}
              >
                ✎ Com notas {notesCount > 0 && `(${notesCount})`}
              </button>
              <button type="button" className="btn" onClick={() => setForm({ pokemon: null })}>
                ＋ Novo espécime
              </button>
              <button type="button" className="btn" onClick={openRandom}>
                ⚄ Aleatório
              </button>
            </div>
          </div>
          <TypeFilter types={availableTypes} selected={selectedType} onSelect={setSelectedType} />

          <p className="result-count" aria-live="polite">
            {pages.status === 'loading' && visible.length === 0 ? (
              'Folheando o caderno…'
            ) : (
              <>
                Exibindo <strong>{visible.length}</strong> de {pages.total}{' '}
                {pages.total === data.pokemon.length ? 'espécimes' : `encontrados (${data.pokemon.length} no caderno)`}
              </>
            )}
          </p>
          <PokemonList
            pokemons={visible}
            status={pages.status}
            error={pages.error}
            hasMore={pages.hasMore}
            remaining={pages.total - visible.length}
            onLoadMore={pages.loadMore}
            onRetry={pages.retry}
            onSelect={setSelectedId}
            favorites={favorites}
            onToggleFavorite={toggleFavorite}
            compareIds={compareIds}
            onToggleCompare={toggleCompare}
            teamIds={teamIds}
            onToggleTeam={toggleTeam}
            notes={notes}
            query={query}
            onReset={resetFilters}
          />
        </main>
      )}

      <CompareTray
        pokemons={comparePokemons}
        onRemove={toggleCompare}
        onClear={() => setCompareIds([])}
        onCompare={() => setComparing(true)}
      />

      {comparing && comparePokemons.length === 2 && (
        <CompareModal first={comparePokemons[0]} second={comparePokemons[1]} onClose={() => setComparing(false)} />
      )}

      {selected && (
        <PokemonDetails
          pokemon={selected}
          owners={owners}
          pokemonById={pokemonById}
          onSelectPokemon={setSelectedId}
          onSelectTrainer={handleSelectTrainer}
          onClose={() => setSelectedId(null)}
          onPrev={prev ? () => setSelectedId(prev.id) : null}
          onNext={next ? () => setSelectedId(next.id) : null}
          isFavorite={favorites.includes(selected.id)}
          onToggleFavorite={toggleFavorite}
          getOwners={getOwners}
          notes={notes}
          onSaveNote={saveNote}
          onEdit={() => setForm({ pokemon: selected })}
          onDelete={handleDelete}
        />
      )}

      {form && (
        <PokemonForm pokemon={form.pokemon} types={data.types} onSubmit={handleSubmitForm} onClose={() => setForm(null)} />
      )}

      <PencilCursor />
    </div>
  )
}

function App() {
  const { data, status, error, reload, addPokemon, editPokemon, removePokemon } = usePokedexData()

  if (status !== 'ready' || !data) {
    return (
      <div className="app">
        <ApiStatus status={status} error={error} onRetry={reload} />
      </div>
    )
  }

  return <PokedexApp data={data} onCreate={addPokemon} onUpdate={editPokemon} onDelete={removePokemon} />
}

export default App

import PokemonCard from './PokemonCard'
import EmptyState from './EmptyState'
import { MAX_TEAM_SIZE } from '../hooks/useTeam'
import { PAGE_SIZE } from '../hooks/usePokemonPages'
import '../css/PokemonList.css'

function PokemonList({
  pokemons,
  status,
  error,
  hasMore,
  remaining,
  onLoadMore,
  onRetry,
  onSelect,
  favorites,
  onToggleFavorite,
  compareIds,
  onToggleCompare,
  teamIds,
  onToggleTeam,
  notes,
  query,
  onReset,
}) {
  const loading = status === 'loading'
  const loadingMore = status === 'loading-more'

  if (pokemons.length === 0) {
    if (status === 'error') return <LoadError message={error} onRetry={onRetry} />
    if (loading) return null
    return <EmptyState query={query} onReset={onReset} />
  }

  const teamFull = (teamIds?.length ?? 0) >= MAX_TEAM_SIZE

  return (
    <>
      <section className={`specimen-grid ${loading ? 'specimen-grid--refreshing' : ''}`} aria-busy={loading}>
        {pokemons.map((pokemon, index) => (
          <div key={pokemon.id} className="specimen-grid__item" style={{ '--i': index % PAGE_SIZE % 12 }}>
            <PokemonCard
              pokemon={pokemon}
              onSelect={onSelect}
              isFavorite={favorites?.includes(pokemon.id)}
              onToggleFavorite={onToggleFavorite}
              isComparing={compareIds?.includes(pokemon.id)}
              onToggleCompare={onToggleCompare}
              isInTeam={teamIds?.includes(pokemon.id)}
              teamFull={teamFull}
              onToggleTeam={onToggleTeam}
              note={notes?.[pokemon.id]}
            />
          </div>
        ))}
      </section>

      <div className="load-more">
        {status === 'error' ? (
          <LoadError message={error} onRetry={onRetry} />
        ) : hasMore ? (
          <button type="button" className="btn load-more__btn" onClick={onLoadMore} disabled={loadingMore || loading}>
            {loadingMore ? 'Folheando…' : `▾ Carregar mais (${Math.min(PAGE_SIZE, remaining)} de ${remaining} restantes)`}
          </button>
        ) : (
          <p className="load-more__end">— fim do caderno —</p>
        )}
      </div>
    </>
  )
}

function LoadError({ message, onRetry }) {
  return (
    <div className="load-more__error" role="alert">
      <p>{message}</p>
      <button type="button" className="btn" onClick={onRetry}>
        Tentar novamente
      </button>
    </div>
  )
}

export default PokemonList

import { useCallback, useEffect, useRef, useState } from 'react'
import { getPokemonPage } from '../api/pokedexApi'

export const PAGE_SIZE = 20
const SEARCH_DELAY = 300
// a API aceita no máximo 200 itens por página
const MAX_RELOAD_PAGES = Math.floor(200 / PAGE_SIZE)

// Valor que só acompanha `value` depois de `delay` ms sem mudanças (evita uma requisição por tecla)
function useDebouncedValue(value, delay) {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(timer)
  }, [value, delay])
  return debounced
}

// Lista da aba Espécimes, filtrada, ordenada e paginada no servidor.
// - mudar qualquer filtro recomeça da primeira página;
// - `loadMore` acrescenta a próxima página ("carregar mais");
// - quando `version` muda (cadastro, edição ou exclusão), recarrega as páginas já abertas
//   numa única requisição, sem perder o ponto em que o usuário estava.
// `ids`: null = sem restrição; [] = nenhum Pokémon (ex.: filtro de favoritos sem favoritos).
// `status`: 'loading' | 'loading-more' | 'ready' | 'error'
export function usePokemonPages({ query, type, sortBy, direction, ids, version }) {
  const debouncedQuery = useDebouncedValue(query, SEARCH_DELAY)
  // os ids viram texto para o efeito só disparar quando o conjunto mudar de fato
  const idsKey = ids ? [...ids].sort((a, b) => a - b).join(',') : null

  const [state, setState] = useState({ items: [], total: 0, pages: 0, status: 'loading', error: '' })
  const controllerRef = useRef(null)
  const pagesRef = useRef(0)
  const filtersRef = useRef(null)
  const lastRequestRef = useRef([0, 1])

  const fetchPages = useCallback(
    (firstPage, pageCount) => {
      controllerRef.current?.abort()
      const controller = new AbortController()
      controllerRef.current = controller
      lastRequestRef.current = [firstPage, pageCount]
      const append = firstPage > 0

      setState((current) => ({ ...current, status: append ? 'loading-more' : 'loading', error: '' }))

      // várias páginas seguidas a partir da primeira = uma página maior (ex.: 3 × 20 = 60 itens)
      const request = append
        ? { page: firstPage, size: PAGE_SIZE }
        : { page: 0, size: PAGE_SIZE * pageCount }

      getPokemonPage(
        {
          ...request,
          sortBy,
          direction,
          query: debouncedQuery,
          type,
          ids: idsKey === null ? undefined : idsKey.split(',').map(Number),
        },
        controller.signal,
      )
        .then((result) => {
          pagesRef.current = firstPage + pageCount
          setState((current) => ({
            items: append ? [...current.items, ...result.content] : result.content,
            total: result.totalElements,
            pages: firstPage + pageCount,
            status: 'ready',
            error: '',
          }))
        })
        .catch((err) => {
          if (err.name === 'AbortError') return
          setState((current) => ({ ...current, status: 'error', error: err.message }))
        })
    },
    [debouncedQuery, type, sortBy, direction, idsKey],
  )

  useEffect(() => {
    if (idsKey === '') {
      controllerRef.current?.abort()
      pagesRef.current = 0
      setState({ items: [], total: 0, pages: 0, status: 'ready', error: '' })
      return
    }

    // mesmos filtros e só `version` mudou: recarrega todas as páginas já abertas
    const filtersChanged = filtersRef.current !== fetchPages
    filtersRef.current = fetchPages
    fetchPages(0, filtersChanged ? 1 : Math.min(Math.max(1, pagesRef.current), MAX_RELOAD_PAGES))

    return () => controllerRef.current?.abort()
  }, [fetchPages, idsKey, version])

  const hasMore = state.items.length < state.total

  const loadMore = useCallback(() => {
    if (state.status === 'loading' || state.status === 'loading-more' || !hasMore) return
    fetchPages(state.pages, 1)
  }, [fetchPages, hasMore, state.pages, state.status])

  // repete exatamente a requisição que falhou
  const retry = useCallback(() => fetchPages(...lastRequestRef.current), [fetchPages])

  // Sorteia um Pokémon entre TODOS os que atendem aos filtros (não só os já carregados)
  const pickRandom = useCallback(async () => {
    if (state.total === 0) return null
    const result = await getPokemonPage({
      page: Math.floor(Math.random() * state.total),
      size: 1,
      sortBy,
      direction,
      query: debouncedQuery,
      type,
      ids: idsKey === null ? undefined : idsKey.split(',').map(Number),
    })
    return result.content[0] ?? null
  }, [state.total, sortBy, direction, debouncedQuery, type, idsKey])

  return {
    items: state.items,
    total: state.total,
    status: state.status,
    error: state.error,
    hasMore,
    loadMore,
    retry,
    pickRandom,
  }
}

// Cliente da API REST (Spring Boot + MongoDB).
// Em desenvolvimento o Vite redireciona /api para o backend (ver vite.config.js);
// para apontar para outro servidor, defina VITE_API_URL (ex.: https://minha-api.com/api).
const BASE_URL = import.meta.env.VITE_API_URL ?? '/api'

async function request(path, options) {
  let response
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      headers: { 'Content-Type': 'application/json' },
      ...options,
    })
  } catch (err) {
    // requisição cancelada de propósito (AbortController): repassa para quem chamou ignorar
    if (err.name === 'AbortError') throw err
    throw new Error('Não foi possível conectar à API. O backend está rodando?')
  }

  if (!response.ok) {
    let message = `Erro ${response.status} ao acessar a API`
    try {
      const body = await response.json()
      if (body.message) message = body.message
    } catch {
      // resposta sem corpo JSON: mantém a mensagem padrão
    }
    throw new Error(message)
  }

  return response.status === 204 ? null : response.json()
}

// Uma página de Pokémon já filtrada e ordenada pelo servidor.
// Resposta: { content, page, size, totalElements, totalPages }
export function getPokemonPage({ page = 0, size = 20, sortBy = 'id', direction = 'asc', query = '', type = 'all', ids } = {}, signal) {
  const params = new URLSearchParams({ page, size, sort: `${sortBy},${direction}` })
  if (query) params.set('name', query)
  if (type !== 'all') params.set('type', type)
  if (ids) params.set('ids', ids.join(','))
  return request(`/pokemons?${params}`, { signal })
}

// Catálogo completo (usado por treinadores, mapa, equipe, evoluções e comparação),
// buscado em páginas de 200, que é o maior tamanho aceito pela API.
export async function getAllPokemons() {
  const all = []
  for (let page = 0; ; page++) {
    const result = await getPokemonPage({ page, size: 200 })
    all.push(...result.content)
    if (page + 1 >= result.totalPages) return all
  }
}

export const getTypes = () => request('/types')
export const getTrainers = () => request('/trainers')

export const createPokemon = (pokemon) => request('/pokemons', { method: 'POST', body: JSON.stringify(pokemon) })
export const updatePokemon = (id, pokemon) =>
  request(`/pokemons/${id}`, { method: 'PUT', body: JSON.stringify(pokemon) })
export const deletePokemon = (id) => request(`/pokemons/${id}`, { method: 'DELETE' })

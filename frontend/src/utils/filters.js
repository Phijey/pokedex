// A pesquisa, o filtro por tipo e a ordenação da lista acontecem na API
// (GET /api/pokemons?name=&type=&sort=). Aqui só preparamos o texto digitado.

// Remove espaços e o prefixo "#" ou "nº" antes de um número: "#025" → "025", "nº 25" → "25".
// A API trata números como início do número da Pokédex e texto como parte do nome.
export function toSearchTerm(text) {
  return text.trim().replace(/^(#|n[o°º]\.?)\s*(?=\d)/i, '')
}

// The database's guarantees in Spanish (docs/es/guarantees.md, ADR 282), from docs/guarantees.md as make guarantees-doc
// copies it from the inventory: the words of its introduction and of its tables said in Spanish, and the rest, which is
// code, names and counts, as it is. The English gets its link to the Spanish, which the inventory does not write, and the
// Spanish the fingerprint of the English it says. Plain Node, no package, from the repository's root.
import { readFileSync, writeFileSync } from 'node:fs'
import { fingerprint } from './parity.mjs'

const ENGLISH = 'docs/guarantees.md'
const SPANISH = 'docs/es/guarantees.md'

// What the inventory writes in words, each said once; a sentence it writes that is not here stops the command.
const SAID = [
  ['# The database\'s guarantees', '# Las garantías de la base de datos'],
  [
    'The rules that the database enforces by itself, whatever a service does, for whoever wants to know what it refuses. Written by `make guarantees-doc` from the catalogue of the migrated test database; do not edit it by hand. Every guarantee below is broken on purpose by at least one case of `make test-guarantees`, which checks that the refusal came from that guarantee (ADR 128). The Cases columns count the cases that break a guarantee and the cases that show the database accepts a value on its edge.',
    'Las reglas que la base de datos hace cumplir por sí misma, haga lo que haga un servicio, para quien quiera saber qué rechaza. Las escribe `make guarantees-doc` a partir del catálogo de la base de datos de pruebas ya migrada; no se editan a mano. Cada garantía de abajo la rompe a propósito al menos un caso de `make test-guarantees`, que comprueba que el rechazo vino de esa garantía (ADR 128). Las columnas «Casos» cuentan los casos que rompen una garantía y los que muestran que la base de datos acepta un valor en su borde.',
  ],
  [
    'Besides these, every table is tried by table: each required column left empty, its primary key repeated and each foreign key of one column pointing nowhere. ADR 134 lists rules that stay in the services, and why.',
    'Además de estas, cada tabla se prueba como tabla: cada columna obligatoria vacía, su clave primaria repetida y cada clave foránea de una columna apuntando a nada. ADR 134 enumera las reglas que se quedan en los servicios, y por qué.',
  ],
  ['| Schema | Tables | Guarantees | Cases |', '| Esquema | Tablas | Garantías | Casos |'],
  ['| Guarantee | Kind | What it says | Cases |', '| Garantía | Tipo | Qué dice | Casos |'],
]

const TO_SPANISH = '[Español](es/guarantees.md)'

/** The Spanish of the document as the inventory writes it, line by line. */
export function spanishOf(english) {
  const said = new Map(SAID)
  const lines = english.split('\n')
  const unsaid = []
  const spanish = lines.map((line, at) => {
    if (said.has(line)) return said.get(line)
    // A row of a table, a heading of a schema or a table, and an empty line are code and names: they stay as they are.
    if (line === '' || line.startsWith('|') || (/^#{2,3} [a-z_.]+$/.test(line) && at > 0)) return line
    unsaid.push(line)
    return line
  })
  if (unsaid.length > 0) throw new Error(`${ENGLISH} says what deploy/docs/guarantees.mjs does not say in Spanish:\n${unsaid.join('\n')}`)
  return spanish
}

if (import.meta.main) {
  const english = readFileSync(ENGLISH, 'utf8')
  // The English as the inventory writes it, and with its link to the Spanish right under its title.
  const bare = english.replace(`\n\n${TO_SPANISH}\n`, '\n')
  const titleEnds = bare.indexOf('\n')
  const linked = `${bare.slice(0, titleEnds)}\n\n${TO_SPANISH}\n${bare.slice(titleEnds + 1)}`
  if (linked !== english) writeFileSync(ENGLISH, linked)
  const [title, ...rest] = spanishOf(bare)
  const pair = `[English](../guarantees.md) <!-- source: sha256 ${fingerprint(linked)} -->`
  writeFileSync(SPANISH, [title, '', pair, ...rest].join('\n'))
  console.log(`${SPANISH} written from ${ENGLISH}`)
}

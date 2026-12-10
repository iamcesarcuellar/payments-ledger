// The API reference (ADR 289): one page for each resource of the OpenAPI document and an index, in English and in Spanish,
// written from the document (docs/api/openapi.json, make openapi) and from the examples recorded against the stack
// (docs/api/examples, make examples), and the OpenAPI document in Spanish. The Spanish of each text of the document is in
// docs/es/api/translations: one file for each resource, by operation and by field, and document.json for the texts the
// whole document shares. Plain Node, no package, from the repository's root.
//   node deploy/docs/api-reference.mjs           writes the pages, docs/es/api/openapi.json and, in the translations, each
//                                                English text that has no Spanish yet, with its Spanish empty;
//   node deploy/docs/api-reference.mjs --check   writes nothing, and fails when a page or the Spanish document is not what
//                                                this writes today; when an operation lacks its summary, its description,
//                                                its list of problem types, or an example of a call that worked or the
//                                                reason it has none; when a parameter or a field lacks its description;
//                                                when an example does not match its schema; when a problem type is not one
//                                                of the catalogue; when the four standard paragraphs of a description are
//                                                not those its extensions give; or when an English text lacks its Spanish,
//                                                or its Spanish does not say the same code, numbers or links.
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { report } from './documents.mjs'
import { fingerprint, numbersOf, slug } from './parity.mjs'

const DOCUMENT = 'docs/api/openapi.json'
const DOCUMENT_ES = 'docs/es/api/openapi.json'
const EXAMPLES = 'docs/api/examples'
const TRANSLATIONS = 'docs/es/api/translations'
const SHARED = `${TRANSLATIONS}/document.json`
const PAGES = { en: 'docs/api/reference', es: 'docs/es/api/reference' }
const CATALOGUE = 'docs/api/problems.md'
const GUIDE = { en: 'docs/api/README.md', es: 'docs/es/api/README.md' }
const PANEL_ES = 'web/src/i18n/locales/es.json'
const METHODS = ['get', 'post', 'put', 'patch', 'delete']
const BASE = 'http://127.0.0.1:8700'
// The items of each list an example's answer shows; the example's file has them all.
const LIST_SHOWN = 3

const readText = (file) => readFileSync(file, 'utf8')
const readJson = (file) => JSON.parse(readText(file))
const json = (value) => `${JSON.stringify(value, null, 2)}\n`
const code = (text) => `\`${text}\``
// A backslash is escaped before a pipe, so that a text's own "\|" cannot end the cell.
const cell = (text) => String(text ?? '').replace(/\s*\n\s*/g, ' ').replace(/\\/g, '\\\\').replace(/\|/g, '\\|')
const pageOf = (tag) => `${tag.toLowerCase().replace(/[^a-z0-9]+/g, '-')}.md`

// --- the words of the pages, in each language ---------------------------------------------------------------------------

const WORDS = {
  en: {
    title: 'API reference',
    other: (file) => `[Español](../../es/api/reference/${file})`,
    intro: [
      'What each operation of the API does, who may call it, what it reads and what it answers, field by field, the errors of its own, and an example of a call that a stack with the demo data answered. It is for whoever writes a client of the API. The [guide](../README.md) says how to authenticate, choose the organization, retry safely and page, and runs its examples against the local stack.',
      'Every page is written from the OpenAPI document, [openapi.json](../openapi.json), which the API serves at `/api/v1/openapi`, and from the examples in [examples](../examples): `make api-reference` writes them, and `make lint` fails when a page is not what the document and the examples give. The same command writes the document in Spanish, `docs/es/api/openapi.json`.',
    ],
    conventions: 'Conventions',
    conventionList: [
      'Every path is under `/api/v1`, but the two that the simulated rail calls, under `/rail/v1`. A body is JSON, and so is an answer, but where an operation says otherwise.',
      'Amounts are JSON integers of the currency\'s minor unit: centavos for COP and cents for USD. Rates are JSON integers in thousandths of a percent: `1200` is 1.2 %.',
      'Instants are ISO 8601 in UTC. A period is `[from, to)`: `from` included, `to` excluded.',
      'An answer writes a member that has no value as `null`: it does not leave it out.',
      'Every error is an RFC 9457 problem, `application/problem+json`, whose `type` ends in `#` and its identifier: the [catalogue](../problems.md) says each one.',
    ],
    resources: 'Resources',
    resourceHeader: ['Resource', 'Operations', 'What it covers'],
    common: 'Errors common to a kind of operation',
    commonIntro: 'Besides the errors of its own, which its page lists, an operation can answer those of its kind:',
    commonHeader: ['Kind', 'When', 'Errors'],
    kinds: {
      every: ['Any', 'Every operation'],
      limited: ['API', 'Every operation under `/api/v1`'],
      parameters: ['Parameters', 'It has parameters in its path or its query'],
      body: ['Body', 'It reads a body'],
      json: ['JSON', 'It reads a JSON body'],
      credential: ['Credential', 'It asks for a session or an API token'],
      write: ['Write', 'A write under `/api/v1`, sent with a session or with no credential'],
      permission: ['Permission', 'It asks for a permission'],
      person: ['Person', 'A person does it for themselves, with a session'],
      organization: ['Organization', 'It acts on an organization, the one of `Organization-Id`'],
      required: ['Key required', 'It requires an `Idempotency-Key`'],
      optional: ['Key optional', 'It reads an `Idempotency-Key` if one is sent'],
    },
    examples: 'Examples',
    exampleList: [
      'Each example is a call that the stack under test answered, with the demo data loaded: synthetic data, set in Medellín. `make examples` records them again.',
      'Identifiers and instants are replaced by fixed ones, in the order they first appear, so that two recordings write the same files; the people of the demo keep theirs. Secrets and signatures are fakes, and say so.',
      'The commands use the variables of the guide: `API` (`http://127.0.0.1:8700/api/v1`), `TOKEN`, an API token of the organization, and `jar` with `ORG` for what only a person signed in may do.',
    ],
    operation: 'Operation',
    summary: 'Summary',
    permission: 'Permission',
    idempotency: 'Idempotency-Key',
    pages: 'Pages',
    parameters: 'Parameters',
    parameterHeader: ['Name', 'In', 'Type', 'Description'],
    body: 'Request body',
    response: 'Response',
    or: ' or ',
    fieldHeader: ['Field', 'Type', 'Description'],
    noFields: 'No body.',
    errors: 'Errors',
    own: 'Of its own',
    noOwn: 'None of its own',
    ofKind: (link, kinds) => `and [the common ones](${link}) of its kinds: ${kinds}`,
    example: 'Example',
    exampleOf: (slug_) => `Example: ${code(slug_)}`,
    noExample: 'No call that works is recorded',
    required: 'required',
    optional: 'optional',
    none: 'none',
    notRead: 'not read',
    byCursor: 'by cursor',
    byNumber: 'by number',
    sessionOrToken: 'a session or an API token',
    sessionOnly: 'a session only',
    noCredential: 'no credential',
    rail: 'the simulated rail, signed',
    in: { path: 'path', query: 'query', header: 'header' },
    lines: (shown, total) => `(the first ${shown} lines of ${total})`,
    binary: (type, size) => `The answer is ${code(type)}, ${size.toLocaleString('en-US')} bytes, not shown.`,
    cut: (file) => `Its lists are cut here to their first ${LIST_SHOWN} items; [the example's file](${file}) has them whole.`,
    exampleFile: (file) => `../examples/${file}`,
    noContent: 'No body.',
  },
  es: {
    title: 'Referencia de la API',
    other: (file) => `[English](../../../api/reference/${file})`,
    intro: [
      'Lo que hace cada operación de la API, quién puede llamarla, lo que lee y lo que responde, campo por campo, sus errores propios y un ejemplo de una llamada que respondió una pila con los datos de demostración. Es para quien escribe un programa cliente de la API. La [guía](../README.md) dice cómo autenticarse, elegir la organización, reintentar sin riesgo y paginar, y corre sus ejemplos contra la pila local.',
      'Cada página se escribe a partir del documento OpenAPI, [openapi.json](../openapi.json), que la API sirve en `/api/v1/openapi`, y de los ejemplos de [examples](../../../api/examples): `make api-reference` las escribe, y `make lint` falla cuando una página no es lo que dan el documento y los ejemplos. El mismo comando escribe el documento en español, `docs/es/api/openapi.json`.',
    ],
    conventions: 'Convenciones',
    conventionList: [
      'Cada ruta está bajo `/api/v1`, salvo las dos que llama el riel simulado, bajo `/rail/v1`. Un cuerpo es JSON, y también una respuesta, salvo donde una operación dice otra cosa.',
      'Los montos son enteros JSON de la unidad menor de la moneda: centavos para COP y centavos de dólar para USD. Los porcentajes son enteros JSON en milésimas de punto porcentual: `1200` es 1,2 %.',
      'Los instantes van en ISO 8601 y en UTC. Un periodo es `[from, to)`: `from` incluido, `to` excluido.',
      'Una respuesta escribe como `null` un campo que no tiene valor: no lo omite.',
      'Cada error es un problema del RFC 9457, `application/problem+json`, cuyo `type` termina en `#` y su identificador: el [catálogo](../problems.md) dice cada uno.',
    ],
    resources: 'Recursos',
    resourceHeader: ['Recurso', 'Operaciones', 'Qué cubre'],
    common: 'Errores comunes a un tipo de operación',
    commonIntro: 'Además de sus errores propios, que lista su página, una operación puede responder los de su tipo:',
    commonHeader: ['Tipo', 'Cuándo', 'Errores'],
    kinds: {
      every: ['Toda', 'Toda operación'],
      limited: ['API', 'Toda operación bajo `/api/v1`'],
      parameters: ['Parámetros', 'Tiene parámetros en su ruta o en su consulta'],
      body: ['Cuerpo', 'Lee un cuerpo'],
      json: ['JSON', 'Lee un cuerpo JSON'],
      credential: ['Credencial', 'Pide una sesión o un token de API'],
      write: ['Escritura', 'Una escritura bajo `/api/v1`, enviada con una sesión o sin credencial'],
      permission: ['Permiso', 'Pide un permiso'],
      person: ['Persona', 'Una persona la hace por sí misma, con una sesión'],
      organization: ['Organización', 'Actúa sobre una organización, la de `Organization-Id`'],
      required: ['Clave obligatoria', 'Exige un `Idempotency-Key`'],
      optional: ['Clave opcional', 'Lee un `Idempotency-Key` si se envía'],
    },
    examples: 'Ejemplos',
    exampleList: [
      'Cada ejemplo es una llamada que respondió la pila de pruebas, con los datos de demostración cargados: datos sintéticos, ambientados en Medellín. `make examples` los vuelve a grabar.',
      'Los identificadores y los instantes se reemplazan por unos fijos, en el orden en que aparecen por primera vez, para que dos grabaciones escriban los mismos archivos; las personas de la demostración conservan los suyos. Los secretos y las firmas son de mentira, y lo dicen.',
      'Los comandos usan las variables de la guía: `API` (`http://127.0.0.1:8700/api/v1`), `TOKEN`, un token de API de la organización, y `jar` con `ORG` para lo que solo puede hacer una persona que inició sesión.',
    ],
    operation: 'Operación',
    summary: 'Resumen',
    permission: 'Permiso',
    idempotency: 'Idempotency-Key',
    pages: 'Páginas',
    parameters: 'Parámetros',
    parameterHeader: ['Nombre', 'En', 'Tipo', 'Descripción'],
    body: 'Cuerpo de la solicitud',
    response: 'Respuesta',
    or: ' o ',
    fieldHeader: ['Campo', 'Tipo', 'Descripción'],
    noFields: 'Sin cuerpo.',
    errors: 'Errores',
    own: 'Propios',
    noOwn: 'Ninguno propio',
    ofKind: (link, kinds) => `y [los comunes](${link}) de sus tipos: ${kinds}`,
    example: 'Ejemplo',
    exampleOf: (slug_) => `Ejemplo: ${code(slug_)}`,
    noExample: 'No se graba una llamada que funcione',
    required: 'obligatorio',
    optional: 'opcional',
    none: 'ninguno',
    notRead: 'no se lee',
    byCursor: 'por cursor',
    byNumber: 'por número',
    sessionOrToken: 'una sesión o un token de API',
    sessionOnly: 'solo una sesión',
    noCredential: 'ninguna credencial',
    rail: 'el riel simulado, con firma',
    in: { path: 'ruta', query: 'consulta', header: 'encabezado' },
    lines: (shown, total) => `(las primeras ${shown} líneas de ${total.toLocaleString('es-CO')})`,
    binary: (type, size) => `La respuesta es ${code(type)}, de ${size.toLocaleString('es-CO')} bytes, y no se muestra.`,
    cut: (file) => `Aquí sus listas se cortan en sus primeros ${LIST_SHOWN} elementos; [el archivo del ejemplo](${file}) las trae enteras.`,
    exampleFile: (file) => `../../../api/examples/${file}`,
    noContent: 'Sin cuerpo.',
  },
}

// The four paragraphs that end each operation's description, as the API writes them (OpenApiConfiguration, ADR 287), and
// their Spanish for the Spanish document.
const PARAGRAPHS = {
  en: {
    rail: '**Permission:** none: the simulated instant-payment rail calls it. Its body is an ISO 20022 message, signed by one of its participants, and so is the answer.',
    panel: '**Permission:** none, and no credential: the panel calls it before a session, to open one or to close it. A write sends the CSRF token of the XSRF-TOKEN cookie (__Host-XSRF-TOKEN over HTTPS) in the X-XSRF-TOKEN header, and only there.',
    person: '**Permission:** none, but only a person signed in to the panel calls this; an API token is answered 403 person-required.',
    any: '**Permission:** none: any member signed in, or any API token of the organization, may call it.',
    people: (permission, also) => `**Permission:** ${code(permission)}, which only a person holds: an API token cannot call this.${also}`,
    granted: (permission, also) => `**Permission:** ${code(permission)}. With a session, the member's role grants it; with an API token, its scopes include it and its creator's role grants it.${also}`,
    also: (list) => ` Some requests also ask for ${list}.`,
    idempotency: {
      required: '**Idempotency-Key:** required: a request without it is refused, and a retry with the same key and body is not executed again.',
      optional: '**Idempotency-Key:** optional: a retry with the same key and body is not executed again.',
      none: '**Idempotency-Key:** not read.',
    },
    pages: {
      cursor: '**Pages:** by cursor: `limit` sets the page size, and an answer that has more carries `nextCursor`, passed back as `cursor` for the next page.',
      before: '**Pages:** by number: `limit` sets the page size, and an answer that has more carries `nextBefore`, passed back as `before` for the next page.',
      none: '**Pages:** none.',
    },
    errors: (list) => (list === '' ? '**Errors:** the common ones (docs/api/reference).' : `**Errors:** ${list}, and the common ones (docs/api/reference).`),
    and: 'and',
  },
  es: {
    rail: '**Permiso:** ninguno: lo llama el riel simulado de pagos inmediatos. Su cuerpo es un mensaje ISO 20022, firmado por uno de sus participantes, y también lo es la respuesta.',
    panel: '**Permiso:** ninguno, y ninguna credencial: el panel lo llama antes de una sesión, para abrirla o para cerrarla. Una escritura envía el token CSRF de la cookie XSRF-TOKEN (__Host-XSRF-TOKEN sobre HTTPS) en el encabezado X-XSRF-TOKEN, y solo allí.',
    person: '**Permiso:** ninguno, pero solo lo llama una persona que inició sesión en el panel; a un token de API se le responde 403 person-required.',
    any: '**Permiso:** ninguno: puede llamarlo cualquier miembro que haya iniciado sesión, o cualquier token de API de la organización.',
    people: (permission, also) => `**Permiso:** ${code(permission)}, que solo tiene una persona: un token de API no puede llamar esto.${also}`,
    granted: (permission, also) => `**Permiso:** ${code(permission)}. Con una sesión, lo otorga el rol del miembro; con un token de API, sus alcances lo incluyen y lo otorga el rol de quien lo creó.${also}`,
    also: (list) => ` Algunas solicitudes piden además ${list}.`,
    idempotency: {
      required: '**Idempotency-Key:** obligatorio: una solicitud sin él se rechaza, y un reintento con la misma clave y el mismo cuerpo no se ejecuta otra vez.',
      optional: '**Idempotency-Key:** opcional: un reintento con la misma clave y el mismo cuerpo no se ejecuta otra vez.',
      none: '**Idempotency-Key:** no se lee.',
    },
    pages: {
      cursor: '**Páginas:** por cursor: `limit` fija el tamaño de la página, y una respuesta que tiene más trae `nextCursor`, que se devuelve como `cursor` para la página siguiente.',
      before: '**Páginas:** por número: `limit` fija el tamaño de la página, y una respuesta que tiene más trae `nextBefore`, que se devuelve como `before` para la página siguiente.',
      none: '**Páginas:** ninguna.',
    },
    errors: (list) => (list === '' ? '**Errores:** los comunes (docs/es/api/reference).' : `**Errores:** ${list}, y los comunes (docs/es/api/reference).`),
    and: 'y',
  },
}

const listed = (codes, and) =>
  codes.length <= 1 ? codes.join('') : `${codes.slice(0, -1).join(', ')} ${and} ${codes.at(-1)}`

/** Who may call an operation, as its extensions and its security say. */
function caller(operation) {
  const security = operation.security ?? []
  if (security.some((requirement) => 'railSignature' in requirement)) return 'rail'
  if (security.length === 0) return 'panel'
  if (operation['x-permission'] !== undefined) return operation['x-person-only'] ? 'people' : 'granted'
  return operation['x-person-only'] ? 'person' : 'any'
}

/** The four standard paragraphs of an operation, in a language, from its extensions. */
function paragraphsOf(operation, language) {
  const words = PARAGRAPHS[language]
  const also = (operation['x-also-permissions'] ?? []).map(code)
  const alsoSaid = also.length === 0 ? '' : words.also(listed(also, words.and))
  const who = caller(operation)
  const permission =
    who === 'people' || who === 'granted' ? words[who](operation['x-permission'], alsoSaid) : words[who]
  const problems = (operation['x-problems'] ?? []).map(code)
  return [
    permission,
    words.idempotency[operation['x-idempotency'] ?? 'none'],
    words.pages[operation['x-pages'] ?? 'none'],
    words.errors(listed(problems, words.and)),
  ].join('\n\n')
}

/** An operation's description without its standard paragraphs. */
function ownDescription(description) {
  const at = (description ?? '').indexOf('**Permission:**')
  return (at < 0 ? (description ?? '') : description.slice(0, at)).trim()
}

// --- the document ----------------------------------------------------------------------------------------------------------

/** Every operation of the document, in its order: key, method, path, group and the operation. */
function operationsOf(document) {
  const found = []
  for (const [path, item] of Object.entries(document.paths)) {
    for (const method of METHODS) {
      const operation = item[method]
      if (operation !== undefined) {
        found.push({ key: `${method.toUpperCase()} ${path}`, method, path, group: operation.tags?.[0] ?? '', operation })
      }
    }
  }
  return found
}

const refName = (schema) => /^#\/components\/schemas\/(.+)$/.exec(schema?.$ref ?? '')?.[1]

/** A schema with its reference followed, and the name of the component it is, if any. */
function resolved(document, schema) {
  const name = refName(schema) ?? refName(schema?.allOf?.length === 1 ? schema.allOf[0] : undefined)
  return { name, schema: name === undefined ? schema : document.components.schemas[name] }
}

const typesOf = (schema) => [schema?.type ?? schema?.types ?? []].flat().filter((type) => type !== 'null')

/** A field's type, said briefly: string, integer (int64), object, object[]... */
function typeOf(document, schema) {
  const { schema: shown } = resolved(document, schema)
  if (shown === undefined) return ''
  const [type] = typesOf(shown)
  if (type === 'array') return `${typeOf(document, shown.items)}[]`
  if (type === undefined && shown.properties !== undefined) return 'object'
  if (type === undefined) return 'any'
  return shown.format === undefined ? type : `${type} (${shown.format})`
}

/**
 * The fields of a schema, flattened: `a`, `a.b`, `a[].b`, each with its type, whether it is required, its description and
 * where its text lives (the component and the property). A component already being written is not opened again.
 */
function fieldsOf(document, schema, prefix = '', seen = new Set()) {
  const { name, schema: shown } = resolved(document, schema)
  if (shown === undefined || (name !== undefined && seen.has(name))) return []
  const inner = typesOf(shown)[0] === 'array' ? resolved(document, shown.items) : { name, schema: shown }
  if (inner.schema?.properties === undefined) return []
  const opened = new Set(seen)
  if (inner.name !== undefined) opened.add(inner.name)
  const base = typesOf(shown)[0] === 'array' ? `${prefix}[]` : prefix
  const rows = []
  for (const [property, propertySchema] of Object.entries(inner.schema.properties)) {
    const path = base === '' ? property : `${base}.${property}`
    rows.push({
      path,
      type: typeOf(document, propertySchema),
      required: (inner.schema.required ?? []).includes(property),
      description: propertySchema.description ?? propertySchema.allOf?.find((part) => part.description)?.description ?? '',
      owner: inner.name,
      property,
    })
    rows.push(...fieldsOf(document, propertySchema, path, opened))
  }
  return rows
}

const contentOf = (holder) => Object.entries(holder?.content ?? {})[0] ?? [undefined, undefined]

/** An operation's answers that are not errors, by their code: [code, response]. */
const successesOf = (operation) => Object.entries(operation.responses ?? {}).filter(([status]) => /^2\d\d$/.test(status)).sort(([one], [other]) => one.localeCompare(other))

/** The response an operation declares for an answer's code: its own code first, then its class (4XX, 5XX). */
const declaredFor = (operation, status) => operation.responses?.[String(status)] ?? operation.responses?.[`${String(status)[0]}XX`]

// The body of every error, the same for every operation: its texts are shared, not of the first group that answers it.
const PROBLEM_SCHEMA = 'Problem'

// --- the translations ------------------------------------------------------------------------------------------------------

/** Every English text of the document, where its Spanish lives: [file, path in it, English]. */
function textsOf(document) {
  const texts = []
  const owners = new Map()
  const fileOf = (group) => `${TRANSLATIONS}/${pageOf(group).replace(/\.md$/, '.json')}`
  for (const tag of document.tags) {
    texts.push([fileOf(tag.name), ['tag', 'name'], tag.name])
    texts.push([fileOf(tag.name), ['tag', 'description'], tag.description ?? ''])
  }
  for (const { key, group, operation } of operationsOf(document)) {
    const file = fileOf(group)
    texts.push([file, ['operations', key, 'summary'], operation.summary ?? ''])
    texts.push([file, ['operations', key, 'description'], ownDescription(operation.description)])
    for (const parameter of operation.parameters ?? []) {
      if (parameter.in === 'header') texts.push([SHARED, ['texts', parameter.description ?? ''], parameter.description ?? ''])
      else texts.push([file, ['operations', key, 'parameters', `${parameter.in} ${parameter.name}`], parameter.description ?? ''])
    }
    const schemas = []
    const [, body] = contentOf(operation.requestBody)
    if (body !== undefined) schemas.push(body.schema)
    for (const response of Object.values(operation.responses ?? {})) {
      texts.push([SHARED, ['texts', response.description ?? ''], response.description ?? ''])
      for (const header of Object.values(response.headers ?? {})) texts.push([SHARED, ['texts', header.description ?? ''], header.description ?? ''])
    }
    for (const [, response] of successesOf(operation)) {
      const [, content] = contentOf(response)
      if (content !== undefined) schemas.push(content.schema)
    }
    for (const schema of schemas) {
      for (const { owner } of fieldsOf(document, schema)) if (owner !== undefined && owner !== PROBLEM_SCHEMA && !owners.has(owner)) owners.set(owner, group)
    }
  }
  if (document.components.schemas[PROBLEM_SCHEMA] !== undefined) {
    for (const { description } of fieldsOf(document, { $ref: `#/components/schemas/${PROBLEM_SCHEMA}` })) texts.push([SHARED, ['texts', description], description])
  }
  for (const [owner, group] of [...owners].sort(([one], [other]) => one.localeCompare(other))) {
    for (const [property, schema] of Object.entries(document.components.schemas[owner].properties ?? {})) {
      const description = schema.description ?? schema.allOf?.find((part) => part.description)?.description ?? ''
      texts.push([fileOf(group), ['schemas', owner, property], description])
    }
  }
  texts.push([SHARED, ['texts', document.info.description], document.info.description])
  for (const scheme of Object.values(document.components.securitySchemes ?? {})) texts.push([SHARED, ['texts', scheme.description], scheme.description])
  for (const server of document.servers ?? []) texts.push([SHARED, ['texts', server.description], server.description])
  return texts
}

/** The translations, file by file. */
function translationsOf(files) {
  const held = new Map()
  for (const file of files) held.set(file, existsSync(file) ? readJson(file) : {})
  return held
}

const at = (object, path) => path.reduce((value, step) => value?.[step], object)
function put(object, path, value) {
  let here = object
  for (const step of path.slice(0, -1)) here = here[step] ??= {}
  here[path.at(-1)] = value
}

/** The Spanish of an English text, or undefined. */
function spanishOf(translations, [file, path, english]) {
  if (english === '') return ''
  const leaf = at(translations.get(file), path)
  if (file === SHARED) return typeof leaf === 'string' && leaf !== '' ? leaf : undefined
  return leaf?.en === english && leaf.es !== '' && leaf.was === undefined ? leaf.es : undefined
}

const codeSpans = (text) => [...text.matchAll(/(`+)([\s\S]*?[^`])\1(?!`)/g)].map(([, , inner]) => inner.trim()).sort()
const linksIn = (text) => [...text.replace(/(`+)[\s\S]*?\1/g, ' ').matchAll(/\]\(([^)\s]+)\)/g)].map(([, target]) => target).sort()
const withoutCode = (text) => text.replace(/(`+)([\s\S]*?[^`])\1(?!`)/g, ' ')

/** What a Spanish text says differently from its English: code, numbers, links. */
function sameFacts(english, spanish) {
  const said = []
  if (JSON.stringify(codeSpans(english)) !== JSON.stringify(codeSpans(spanish))) said.push('code')
  const [one, other] = [numbersOf(withoutCode(english), 'en').sort(), numbersOf(withoutCode(spanish), 'es').sort()]
  if (JSON.stringify(one) !== JSON.stringify(other)) said.push(`numbers (${one.join(' ')} / ${other.join(' ')})`)
  if (JSON.stringify(linksIn(english)) !== JSON.stringify(linksIn(spanish))) said.push('links')
  return said
}

// --- the examples ----------------------------------------------------------------------------------------------------------

function examplesOf() {
  const examples = new Map()
  const reasons = new Map()
  const exampleFiles = new Map()
  if (!existsSync(EXAMPLES)) return { examples, reasons, exampleFiles }
  for (const file of readdirSync(EXAMPLES).filter((name) => name.endsWith('.json')).sort()) {
    const held = readJson(`${EXAMPLES}/${file}`)
    for (const [key, list] of Object.entries(held.examples ?? {})) {
      examples.set(key, list)
      exampleFiles.set(key, file)
    }
    for (const [key, reason] of Object.entries(held.reasons ?? {})) reasons.set(key, { reason, file: `${EXAMPLES}/${file}` })
  }
  return { examples, reasons, exampleFiles }
}

/** Where a value does not match its schema, each said with its JSON path. The document says no nullability: null passes. */
function mismatches(document, value, schema, where, said = []) {
  const { schema: shown } = resolved(document, schema)
  if (shown === undefined || value === null) return said
  const [type] = typesOf(shown)
  const kind = Array.isArray(value) ? 'array' : typeof value
  if (shown.enum !== undefined && !shown.enum.includes(value)) said.push(`${where} is ${JSON.stringify(value)}, not one of its values`)
  if (type === 'array' || (type === undefined && kind === 'array')) {
    if (kind !== 'array') said.push(`${where} is not an array`)
    else value.forEach((item, index) => mismatches(document, item, shown.items, `${where}[${index}]`, said))
  } else if (type === 'object' || (type === undefined && shown.properties !== undefined)) {
    if (kind !== 'object') said.push(`${where} is not an object`)
    else {
      const properties = shown.properties ?? {}
      const open = shown.additionalProperties
      for (const [member, item] of Object.entries(value)) {
        if (member in properties) mismatches(document, item, properties[member], `${where}.${member}`, said)
        else if (open !== undefined && open !== false) mismatches(document, item, open === true ? undefined : open, `${where}.${member}`, said)
        else said.push(`${where}.${member} is not in the document`)
      }
      for (const member of shown.required ?? []) if (!(member in value)) said.push(`${where}.${member} is required and missing`)
    }
  } else if (type === 'integer' && !Number.isInteger(value)) said.push(`${where} is not an integer`)
  else if (type === 'number' && kind !== 'number') said.push(`${where} is not a number`)
  else if (type === 'boolean' && kind !== 'boolean') said.push(`${where} is not a boolean`)
  else if (type === 'string') {
    if (kind !== 'string') said.push(`${where} is not a string`)
    else if (shown.format === 'uuid' && !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value)) said.push(`${where} is not a UUID`)
    else if (shown.format === 'date-time' && Number.isNaN(Date.parse(value))) said.push(`${where} is not an instant`)
    else if (shown.format === 'date' && !/^\d{4}-\d{2}-\d{2}$/.test(value)) said.push(`${where} is not a date`)
  }
  return said
}

const PROBLEM = new Set(['type', 'title', 'status', 'detail', 'instance'])

// --- the pages -------------------------------------------------------------------------------------------------------------

/** The rows of the catalogue: identifier → status. */
function catalogue() {
  const statuses = new Map()
  for (const [, slug_, status] of readText(CATALOGUE).matchAll(/^\| \[([a-z0-9-]+)\]\(#[a-z0-9-]+\) \| (\d{3}) \|/gm)) statuses.set(slug_, Number(status))
  return statuses
}

const problemLink = (slug_, statuses) => `[${code(slug_)}](../problems.md#${slug_}) (${statuses.get(slug_) ?? '?'})`

// The errors common to a kind of operation, said once on the index.
// The errors common to a kind of operation, as the code answers them: the request limits and CSRF are the API's
// (/api/v1), not the rail's; every permission that fails is permission-denied, also one only a person holds, asked by an
// API token; person-required comes from what a person does for themselves (@PersonOnly).
const COMMON = {
  every: ['internal-error'],
  limited: ['too-many-requests'],
  parameters: ['invalid-parameter'],
  body: ['request-too-large'],
  json: ['malformed-request', 'invalid-request'],
  credential: ['authentication-required', 'token-invalid'],
  write: ['csrf-token-invalid'],
  permission: ['permission-denied'],
  person: ['person-required'],
  organization: ['organization-required', 'organization-not-found'],
  required: ['idempotency-key-required', 'idempotency-key-invalid', 'idempotency-key-reused'],
  optional: ['idempotency-key-invalid', 'idempotency-key-reused'],
}

/** The kinds of common errors an operation can answer, from what the document says of it. */
function kindsOf(entry) {
  const { operation, method, path } = entry
  const parameters = operation.parameters ?? []
  const security = operation.security ?? []
  const api = path.startsWith('/api/v1/')
  const kinds = ['every']
  if (api) kinds.push('limited')
  if (parameters.some((parameter) => parameter.in === 'path' || parameter.in === 'query')) kinds.push('parameters')
  if (operation.requestBody !== undefined) kinds.push('body')
  if (operation.requestBody?.content?.['application/json'] !== undefined) kinds.push('json')
  if (security.length > 0 && !security.some((requirement) => 'railSignature' in requirement)) kinds.push('credential')
  if (method !== 'get' && api) kinds.push('write')
  if (operation['x-permission'] !== undefined) kinds.push('permission')
  if (operation['x-person-only'] === true && operation['x-permission'] === undefined) kinds.push('person')
  if (parameters.some((parameter) => parameter.in === 'header' && parameter.name === 'Organization-Id')) kinds.push('organization')
  if (operation['x-idempotency'] === 'required' || operation['x-idempotency'] === 'optional') kinds.push(operation['x-idempotency'])
  return kinds
}

const table = (header, rows) =>
  [`| ${header.join(' | ')} |`, `| ${header.map(() => '---').join(' | ')} |`, ...rows.map((row) => `| ${row.map(cell).join(' | ')} |`)].join('\n')

/** The command that sends an example's request, as the guide's examples send theirs. */
function command(request) {
  const url = request.path.startsWith('/api/v1/') ? `$API${request.path.slice('/api/v1'.length)}` : `${BASE}${request.path}`
  const parts = ['curl -s']
  if (request.method !== 'GET') parts.push(`-X ${request.method}`)
  if (request.credential === 'token') parts.push('-H "Authorization: Bearer $TOKEN"')
  if (request.credential === 'session') {
    parts.push('-b jar -c jar')
    if (request.method !== 'GET') parts.push(`-H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)"`)
    if (request.organization) parts.push('-H "Organization-Id: $ORG"')
  }
  for (const [name, value] of Object.entries(request.headers ?? {})) parts.push(`-H '${name}: ${value}'`)
  const lines = [`${parts.join(' ')} "${url}"`]
  if (typeof request.body === 'string') {
    return `${parts.join(' ')} -H 'Content-Type: application/xml' "${url}" \\\n  --data-binary @- <<'XML'\n${request.body.replace(/\r\n/g, '\n')}\nXML`
  }
  if (request.body !== undefined) {
    const compact = JSON.stringify(request.body)
    lines[0] = `${parts.join(' ')} -H 'Content-Type: application/json' "${url}"`
    if (compact.length <= 72 && !compact.includes("'")) lines.push(`  -d '${compact}'`)
    else return `${lines[0]} \\\n  --data-binary @- <<'JSON'\n${JSON.stringify(request.body, null, 2)}\nJSON`
  }
  return lines.join(' \\\n')
}

/** A value with each of its lists cut to its first items, and whether one was cut. */
function cutLists(value) {
  if (Array.isArray(value)) {
    const items = value.slice(0, LIST_SHOWN).map((item) => cutLists(item))
    return { value: items.map((item) => item.value), cut: value.length > LIST_SHOWN || items.some((item) => item.cut) }
  }
  if (value !== null && typeof value === 'object') {
    const members = Object.entries(value).map(([key, item]) => [key, cutLists(item)])
    return { value: Object.fromEntries(members.map(([key, item]) => [key, item.value])), cut: members.some(([, item]) => item.cut) }
  }
  return { value, cut: false }
}

/** An example's answer: its status, its type and its body, a long text cut to its first lines, a long list to its first items. */
function answer(response, words, file) {
  const head = `HTTP/1.1 ${response.status}${response.type === undefined ? '' : `\nContent-Type: ${response.type}`}`
  if (response.size !== undefined) return { block: head, note: words.binary(response.type, response.size) }
  if (response.body === undefined) return { block: head, note: '' }
  if (typeof response.body === 'string') {
    // A page's lines end in LF, as the repository keeps every text file: a CSV's CRLF would not survive a checkout.
    const lines = response.body.replace(/\r\n/g, '\n').replace(/\n$/, '').split('\n')
    const shown = lines.slice(0, 12)
    return { block: `${head}\n\n${shown.join('\n')}`, note: lines.length > 12 ? words.lines(12, lines.length) : '' }
  }
  const { value, cut } = cutLists(response.body)
  return { block: `${head}\n\n${JSON.stringify(value, null, 2)}`, note: cut ? words.cut(file) : '' }
}

function fieldTable(document, schema, words, describe) {
  const rows = fieldsOf(document, schema).map((field) => [
    code(field.path),
    field.required ? `${field.type}, ${words.required}` : field.type,
    describe(field),
  ])
  return rows.length === 0 ? null : table(words.fieldHeader, rows)
}

/** The anchor of the index's section of common errors, in a language. */
const commonAnchor = (language) => `README.md#${slug(WORDS[language].common)}`

function operationSection(document, entry, language, context) {
  const { key, operation } = entry
  const words = WORDS[language]
  const say = (text) => context.say(text, language)
  // The method and path as code: a heading that ends in a path parameter's "}" would read as heading attributes to
  // the link check's Markdown parser, which GitHub's does not have, and the anchor would differ between the two.
  const out = [`## ${code(key)}`, '']
  out.push(`**${say(context.textOf(entry, 'summary'))}**`, '')
  const own = say(context.textOf(entry, 'description'))
  if (own !== '') out.push(own, '')
  const who = caller(operation)
  const credential = { rail: words.rail, panel: words.noCredential, person: words.sessionOnly, people: words.sessionOnly, granted: words.sessionOrToken, any: words.sessionOrToken }[who]
  const permission = operation['x-permission'] === undefined ? `${words.none}; ${credential}` : `${code(operation['x-permission'])}; ${credential}`
  const idempotency = { required: words.required, optional: words.optional, none: words.notRead }[operation['x-idempotency'] ?? 'none']
  const pages = { cursor: words.byCursor, before: words.byNumber, none: words.none }[operation['x-pages'] ?? 'none']
  out.push(table([words.permission, words.idempotency, words.pages], [[permission, idempotency, pages]]), '')
  const parameters = operation.parameters ?? []
  if (parameters.length > 0) {
    out.push(`**${words.parameters}**`, '')
    out.push(
      table(
        words.parameterHeader,
        parameters.map((parameter) => [
          code(parameter.name),
          words.in[parameter.in] ?? parameter.in,
          parameter.required ? `${typeOf(document, parameter.schema)}, ${words.required}` : typeOf(document, parameter.schema),
          say(parameter.in === 'header' ? context.shared(parameter.description) : context.textOf(entry, 'parameter', parameter)),
        ]),
      ),
      '',
    )
  }
  const [bodyType, body] = contentOf(operation.requestBody)
  if (body !== undefined) {
    out.push(`**${words.body}** (${code(bodyType)}${operation.requestBody.required ? `, ${words.required}` : ''})`, '')
    out.push(fieldTable(document, body.schema, words, (field) => say(context.fieldText(field))) ?? words.noFields, '')
  }
  const recorded = context.examples.get(key) ?? []
  const worked = recorded.find((example) => example.response.status < 300)
  // The answers that are not errors, as the document declares them; those with the same body are said once.
  const answers = new Map()
  for (const [status, response] of successesOf(operation)) {
    const [type, content] = contentOf(response)
    const same = JSON.stringify([type, content?.schema])
    answers.set(same, { statuses: [...(answers.get(same)?.statuses ?? []), status], type, content })
  }
  for (const { statuses, type, content } of answers.values()) {
    out.push(`**${words.response}** (${statuses.map(code).join(words.or)}${type === undefined ? '' : `, ${code(type)}`})`, '')
    out.push((content === undefined ? null : fieldTable(document, content.schema, words, (field) => say(context.fieldText(field)))) ?? words.noContent, '')
  }
  const problems = operation['x-problems'] ?? []
  out.push(`**${words.errors}**`, '')
  const kinds = kindsOf(entry).map((kind) => words.kinds[kind][0]).join(', ')
  out.push(`${problems.length === 0 ? words.noOwn : `${words.own}: ${problems.map((slug_) => problemLink(slug_, context.statuses)).join(', ')}`}; ${words.ofKind(commonAnchor(language), kinds)}.`, '')
  if (worked === undefined) {
    const reason = context.reasons.get(key)
    out.push(`**${words.noExample}**: ${reason === undefined ? '' : say(context.reasonText(key, reason.reason))}`, '')
  }
  for (const example of recorded) {
    const problem = /#([a-z0-9-]+)$/.exec(example.response.body?.type ?? '')?.[1]
    out.push(`**${example.response.status >= 400 && problem !== undefined ? words.exampleOf(problem) : words.example}**`, '')
    out.push('```sh', command(example.request), '```', '')
    const { block, note } = answer(example.response, words, words.exampleFile(context.exampleFiles.get(key)))
    out.push('```http', block, '```', '')
    if (note !== '') out.push(note, '')
  }
  return out.join('\n')
}

function groupPage(document, tag, entries, language, context) {
  const file = pageOf(tag.name)
  const out = [`# ${context.say(tag.name, language, ['tag', 'name'], tag.name)}`, '']
  out.push(language === 'en' ? WORDS.en.other(file) : `${WORDS.es.other(file)} <!-- source: sha256 ${context.englishFingerprint(file)} -->`, '')
  const description = context.say(tag.description ?? '', language, ['tag', 'description'], tag.name)
  if (description !== '') out.push(description, '')
  out.push(table([WORDS[language].operation, WORDS[language].summary], entries.map((entry) => [`[${code(entry.key)}](#${slug(entry.key)})`, context.say(context.textOf(entry, 'summary'), language)])), '')
  for (const entry of entries) out.push(operationSection(document, entry, language, context))
  return `${out.join('\n').replace(/\n{3,}/g, '\n\n').trimEnd()}\n`
}

function indexPage(document, groups, language, context) {
  const words = WORDS[language]
  const out = [`# ${words.title}`, '']
  out.push(language === 'en' ? words.other('README.md') : `${words.other('README.md')} <!-- source: sha256 ${context.englishFingerprint('README.md')} -->`, '')
  for (const paragraph of words.intro) out.push(paragraph, '')
  out.push(`## ${words.conventions}`, '', ...words.conventionList.map((item) => `- ${item}`), '')
  out.push(`## ${words.resources}`, '')
  out.push(table(words.resourceHeader, groups.map(({ tag, entries }) => [`[${context.say(tag.name, language, ['tag', 'name'], tag.name)}](${pageOf(tag.name)})`, String(entries.length), context.say(tag.description ?? '', language, ['tag', 'description'], tag.name)])), '')
  out.push(`## ${words.common}`, '', words.commonIntro, '')
  out.push(table(words.commonHeader, Object.entries(COMMON).map(([kind, slugs]) => [`**${words.kinds[kind][0]}**`, words.kinds[kind][1], slugs.map((slug_) => problemLink(slug_, context.statuses)).join(', ')])), '')
  out.push(`## ${words.examples}`, '', ...words.exampleList.map((item) => `- ${item}`), '')
  return `${out.join('\n').trimEnd()}\n`
}

// --- the Spanish document --------------------------------------------------------------------------------------------------

function spanishDocument(document, context) {
  const spanish = structuredClone(document)
  const names = new Map(document.tags.map((tag) => [tag.name, context.say(tag.name, 'es', ['tag', 'name'], tag.name)]))
  spanish.info.description = context.say(context.shared(document.info.description), 'es')
  spanish.tags = document.tags.map((tag) => ({ ...tag, name: names.get(tag.name), description: context.say(tag.description ?? '', 'es', ['tag', 'description'], tag.name) }))
  for (const server of spanish.servers ?? []) server.description = context.say(context.shared(server.description), 'es')
  for (const scheme of Object.values(spanish.components.securitySchemes ?? {})) scheme.description = context.say(context.shared(scheme.description), 'es')
  for (const entry of operationsOf(document)) {
    const target = spanish.paths[entry.path][entry.method]
    target.tags = (target.tags ?? []).map((name) => names.get(name) ?? name)
    target.summary = context.say(context.textOf(entry, 'summary'), 'es')
    const own = context.say(context.textOf(entry, 'description'), 'es')
    target.description = own === '' ? paragraphsOf(entry.operation, 'es') : `${own}\n\n${paragraphsOf(entry.operation, 'es')}`
    for (const parameter of target.parameters ?? []) {
      parameter.description = context.say(parameter.in === 'header' ? context.shared(parameter.description) : context.textOf(entry, 'parameter', parameter), 'es')
    }
    for (const response of Object.values(target.responses ?? {})) {
      response.description = context.say(context.shared(response.description), 'es')
      for (const header of Object.values(response.headers ?? {})) header.description = context.say(context.shared(header.description), 'es')
    }
  }
  for (const [name, schema] of Object.entries(spanish.components.schemas)) {
    for (const [property, propertySchema] of Object.entries(schema.properties ?? {})) {
      const english = document.components.schemas[name].properties[property]
      const text = english.description ?? english.allOf?.find((part) => part.description)?.description
      if (text === undefined) continue
      const said = context.say(context.fieldText({ owner: name, property, description: text }), 'es')
      if (propertySchema.description !== undefined) propertySchema.description = said
      else propertySchema.allOf.find((part) => part.description).description = said
    }
  }
  return spanish
}

// --- all of it --------------------------------------------------------------------------------------------------------------

function build() {
  const findings = []
  const document = readJson(DOCUMENT)
  const statuses = catalogue()
  const { examples, reasons, exampleFiles } = examplesOf()
  const texts = textsOf(document)
  const files = [...new Set(texts.map(([file]) => file))]
  const translations = translationsOf(files)
  // Where each English text is, to find its Spanish: by its file and its path.
  const where = new Map(texts.map(([file, path, english]) => [`${file}\u0000${path.join('\u0000')}`, [file, path, english]]))
  const groupFile = (group) => `${TRANSLATIONS}/${pageOf(group).replace(/\.md$/, '.json')}`
  const owners = new Map(texts.filter(([, path]) => path[0] === 'schemas').map(([file, path]) => [`${path[1]}\u0000${path[2]}`, file]))
  // A text is carried as a marker until it is said: { text, file, path }.
  const context = {
    statuses,
    examples,
    exampleFiles,
    reasons,
    textOf: (entry, what, parameter) => {
      const file = groupFile(entry.group)
      if (what === 'summary') return { file, path: ['operations', entry.key, 'summary'], text: entry.operation.summary ?? '' }
      if (what === 'description') return { file, path: ['operations', entry.key, 'description'], text: ownDescription(entry.operation.description) }
      return { file, path: ['operations', entry.key, 'parameters', `${parameter.in} ${parameter.name}`], text: parameter.description ?? '' }
    },
    fieldText: (field) =>
      field.owner === PROBLEM_SCHEMA
        ? { file: SHARED, path: ['texts', field.description], text: field.description }
        : { file: owners.get(`${field.owner}\u0000${field.property}`) ?? SHARED, path: ['schemas', field.owner, field.property], text: field.description },
    shared: (text) => ({ file: SHARED, path: ['texts', text ?? ''], text: text ?? '' }),
    reasonText: (key, reason) => ({ file: SHARED, path: ['reasons', key], text: reason, reason: true }),
    say: (marker, language, path, group) => {
      const { file, path: textPath, text } = typeof marker === 'string' ? { file: groupFile(group ?? ''), path, text: marker } : marker
      if (language === 'en' || text === '' || text === undefined) return text ?? ''
      if (marker.reason) {
        const leaf = at(translations.get(SHARED), textPath)
        return leaf?.en === text && leaf.es ? leaf.es : `${text}`
      }
      const spanish = spanishOf(translations, [file, textPath, text])
      return spanish ?? text
    },
    englishFingerprint: () => '',
  }
  const tags = [...document.tags].sort((one, other) => one.name.localeCompare(other.name))
  const groups = tags.map((tag) => ({ tag, entries: operationsOf(document).filter((entry) => entry.group === tag.name) }))
  const written = new Map()
  for (const { tag, entries } of groups) written.set(`${PAGES.en}/${pageOf(tag.name)}`, groupPage(document, tag, entries, 'en', context))
  written.set(`${PAGES.en}/README.md`, indexPage(document, groups, 'en', context))
  context.englishFingerprint = (file) => fingerprint(written.get(`${PAGES.en}/${file}`))
  for (const { tag, entries } of groups) written.set(`${PAGES.es}/${pageOf(tag.name)}`, groupPage(document, tag, entries, 'es', context))
  written.set(`${PAGES.es}/README.md`, indexPage(document, groups, 'es', context))
  written.set(DOCUMENT_ES, json(spanishDocument(document, context)))

  // What every operation, parameter and field must have.
  for (const entry of operationsOf(document)) {
    const { key, operation } = entry
    if (!operation.summary) findings.push(`${DOCUMENT}: ${key} needs its summary (@Operation)`)
    else if (operation.summary.length > 80 || /\.$/.test(operation.summary) || operation.summary.includes('\n')) findings.push(`${DOCUMENT}: ${key}: a summary is one line of at most 80 characters, with no final period`)
    if (ownDescription(operation.description) === '') findings.push(`${DOCUMENT}: ${key} needs its description (@Operation)`)
    if (operation['x-problems'] === undefined) findings.push(`${DOCUMENT}: ${key} needs its list of problem types (@ApiProblems)`)
    for (const problem of operation['x-problems'] ?? []) if (!statuses.has(problem)) findings.push(`${DOCUMENT}: ${key} lists ${problem}, which the catalogue does not have`)
    const paragraphs = (operation.description ?? '').slice((operation.description ?? '').indexOf('**Permission:**'))
    if (paragraphs !== paragraphsOf(operation, 'en')) findings.push(`${DOCUMENT}: ${key}: the standard paragraphs of its description are not those its extensions give`)
    for (const parameter of operation.parameters ?? []) if (!parameter.description) findings.push(`${DOCUMENT}: ${key}: the parameter ${parameter.name} needs its description (@Parameter)`)
    const recorded = examples.get(key) ?? []
    if (!recorded.some((example) => example.response.status < 300) && !reasons.has(key)) findings.push(`${EXAMPLES}: ${key} needs an example of a call that worked, or the reason it has none`)
    for (const [index, example] of recorded.entries()) {
      const label = `${EXAMPLES}: ${key}, example ${index + 1}`
      if (example.request.method !== entry.method.toUpperCase()) findings.push(`${label}: its request is not a ${entry.method.toUpperCase()}`)
      const pattern = new RegExp(`^${entry.path.replace(/\{[^}]+\}/g, '[^/?]+')}(\\?.*)?$`)
      if (!pattern.test(example.request.path)) findings.push(`${label}: its request is not for ${entry.path}`)
      const [, requestBody] = contentOf(operation.requestBody)
      if (example.request.body !== undefined && requestBody !== undefined) for (const said of mismatches(document, example.request.body, requestBody.schema, 'request')) findings.push(`${label}: ${said}`)
      const { status, type, body } = example.response
      // The answer is one the document declares: its code, or its class for an error, and its type.
      const declared = declaredFor(operation, status)
      const declaredTypes = Object.keys(declared?.content ?? {})
      const answered = type?.split(';')[0].trim()
      if (declared === undefined) findings.push(`${label}: it is answered ${status}, which the document does not declare`)
      else if (answered === undefined ? declaredTypes.length > 0 : !declaredTypes.includes(answered)) {
        findings.push(`${label}: it is answered ${answered ?? 'with no body'}, and the document declares ${declaredTypes.join(', ') || 'no body'} for ${status}`)
      }
      if (status >= 400) {
        if (type !== 'application/problem+json') findings.push(`${label}: an error is answered as application/problem+json`)
        const problem = /#([a-z0-9-]+)$/.exec(body?.type ?? '')?.[1]
        if (problem !== undefined && !statuses.has(problem)) findings.push(`${label}: ${problem} is not in the catalogue`)
        if (problem !== undefined && statuses.get(problem) !== status) findings.push(`${label}: ${problem} is answered ${statuses.get(problem)}, not ${status}`)
        if (body?.status !== status) findings.push(`${label}: the problem's status is not the answer's`)
        for (const member of PROBLEM) if (member !== 'instance' && body?.[member] === undefined) findings.push(`${label}: the problem lacks its ${member}`)
      } else if (body !== undefined && typeof body !== 'string') {
        const content = declared?.content?.[answered]
        if (content === undefined) findings.push(`${label}: the document says no body for its answer`)
        else for (const said of mismatches(document, body, content.schema, 'response')) findings.push(`${label}: ${said}`)
      }
    }
  }
  for (const key of reasons.keys()) if (!operationsOf(document).some((entry) => entry.key === key)) findings.push(`${EXAMPLES}: the reason for ${key}, which is no operation`)
  for (const key of examples.keys()) if (!operationsOf(document).some((entry) => entry.key === key)) findings.push(`${EXAMPLES}: examples of ${key}, which is no operation`)
  for (const [name, schema] of Object.entries(document.components.schemas)) {
    if (![...owners.keys()].some((owner) => owner.startsWith(`${name}\u0000`)) && Object.keys(schema.properties ?? {}).length > 0) continue
    for (const [property, propertySchema] of Object.entries(schema.properties ?? {})) {
      const description = propertySchema.description ?? propertySchema.allOf?.find((part) => part.description)?.description
      if (!description) findings.push(`${DOCUMENT}: ${name}.${property} needs its description (@Schema)`)
    }
  }

  // Every English text with its Spanish, saying the same code, numbers and links.
  const updated = new Map([...translations].map(([file, held]) => [file, structuredClone(held)]))
  for (const [file, path, english] of texts) {
    if (english === '') continue
    const held = updated.get(file)
    if (file === SHARED) {
      const spanish = at(held, path)
      if (typeof spanish !== 'string' || spanish === '') {
        findings.push(`${file}: «${english.slice(0, 60)}» needs its Spanish`)
        put(held, path, '')
      } else for (const said of sameFacts(english, spanish)) findings.push(`${file}: the Spanish of «${english.slice(0, 60)}» does not say the same ${said} as its English`)
      continue
    }
    const leaf = at(held, path)
    const label = `${file}: ${path.slice(1).join(' · ')}`
    if (leaf === undefined) {
      findings.push(`${label} needs its Spanish`)
      put(held, path, { en: english, es: '' })
    } else if (leaf.en !== english) {
      findings.push(`${label}: its English changed; check its Spanish, then take out "was"`)
      put(held, path, { en: english, es: leaf.es ?? '', was: leaf.was ?? leaf.en })
    } else if (leaf.was !== undefined) findings.push(`${label}: its English changed; check its Spanish, then take out "was"`)
    else if (!leaf.es) findings.push(`${label} needs its Spanish`)
    else for (const said of sameFacts(english, leaf.es)) findings.push(`${label}: its Spanish does not say the same ${said} as its English`)
  }
  for (const [key, { reason }] of reasons) {
    const held = updated.get(SHARED)
    const leaf = at(held, ['reasons', key])
    if (leaf === undefined || leaf.en !== reason) {
      findings.push(`${SHARED}: the reason for ${key} needs its Spanish`)
      put(held, ['reasons', key], { en: reason, es: leaf?.en === reason ? leaf.es : '', ...(leaf !== undefined && leaf.en !== reason ? { was: leaf.en } : {}) })
    } else if (!leaf.es) findings.push(`${SHARED}: the reason for ${key} needs its Spanish`)
    else for (const said of sameFacts(reason, leaf.es)) findings.push(`${SHARED}: the reason for ${key}: its Spanish does not say the same ${said} as its English`)
  }
  // What the translations hold that the document no longer says.
  for (const [file, held] of updated) {
    const walk = (value, path) => {
      if (file === SHARED && path[0] === 'texts' && path.length === 2) {
        if (!where.has(`${file}\u0000${path.join('\u0000')}`)) {
          findings.push(`${file}: «${path[1].slice(0, 60)}» is no text of the document now`)
          delete held.texts[path[1]]
        }
        return
      }
      if (file === SHARED && path[0] === 'reasons' && path.length === 2) {
        if (!reasons.has(path[1])) {
          findings.push(`${file}: the reason for ${path[1]} is no reason of the examples now`)
          delete held.reasons[path[1]]
        }
        return
      }
      if (value !== null && typeof value === 'object' && !('en' in value)) for (const [step, inner] of Object.entries(value)) walk(inner, [...path, step])
      else if (!where.has(`${file}\u0000${path.join('\u0000')}`)) {
        findings.push(`${file}: ${path.join(' · ')} is no text of the document now`)
        const parent = at(held, path.slice(0, -1))
        delete parent[path.at(-1)]
      }
    }
    walk(held, [])
  }
  for (const [file, held] of updated) written.set(file, json(sorted(held)))
  return { written, findings }
}

/** An object with its keys in order, at every depth, so that the files of the translations change only where they must. */
function sorted(value) {
  if (Array.isArray(value) || value === null || typeof value !== 'object') return value
  if ('en' in value) return value
  return Object.fromEntries(Object.keys(value).sort().map((key) => [key, sorted(value[key])]))
}

if (import.meta.main) {
  const { written, findings } = build()
  const translationsLeft = (file) => file.startsWith(`${TRANSLATIONS}/`)
  if (process.argv.includes('--check')) {
    for (const [file, text] of written) {
      if (translationsLeft(file)) continue
      if (!existsSync(file)) findings.push(`${file} is missing (make api-reference writes it)`)
      else if (readText(file) !== text) findings.push(`${file} is not what make api-reference writes today`)
    }
    for (const language of ['en', 'es']) {
      if (!existsSync(PAGES[language])) continue
      for (const name of readdirSync(PAGES[language])) if (!written.has(`${PAGES[language]}/${name}`)) findings.push(`${PAGES[language]}/${name} is no page of the reference now`)
    }
    report('the API reference is what the document and its examples give, complete, and said in Spanish', findings)
  } else {
    for (const language of ['en', 'es']) mkdirSync(PAGES[language], { recursive: true })
    mkdirSync(TRANSLATIONS, { recursive: true })
    let changed = 0
    for (const [file, text] of written) {
      if (existsSync(file) && readText(file) === text) continue
      writeFileSync(file, text)
      changed += 1
    }
    for (const language of ['en', 'es']) {
      for (const name of readdirSync(PAGES[language])) if (!written.has(`${PAGES[language]}/${name}`)) findings.push(`${PAGES[language]}/${name} is no page of the reference now: remove it`)
    }
    console.log(`   ${changed} files of the reference written`)
    const left = findings.filter((finding) => !finding.includes('is not what make api-reference writes today'))
    report('the API reference is written', left)
  }
}

// make cloud-cost (docs/operations/cloud-cost.md, ADR 254), inside the container of the cloud's checks: what each size of
// the cloud environment would cost, its resources (from its plan) by the prices AWS publishes (deploy/cloud/prices.json).
// It writes the document's tables, and those of its Spanish (deploy/cloud/cost-es.mjs, ADR 282); with --check it writes
// nothing, and fails when a document says something else. Either way it warns when the prices are more than 180 days old;
// --today=<date> says what day it is taken to be.
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { spanishTables } from './cost-es.mjs'
import { asked, cheaper, key, lines } from './pieces.mjs'
import { Environment, sizes } from './terraform.mjs'

const daysGood = 180
const document = 'docs/operations/cloud-cost.md'
const spanish = 'docs/es/operations/cloud-cost.md'

const read = (root, name) => JSON.parse(readFileSync(`${root}/deploy/cloud/${name}.json`, 'utf8'))

const decimals = (least, most) => new Intl.NumberFormat('en-US', { minimumFractionDigits: least, maximumFractionDigits: most })
const money = (usd) => decimals(2, 2).format(usd)
const whole = (number) => decimals(0, 0).format(number)
// The prices of one request are too small to read: they are said by ten thousand.
const each = (usd) => (usd < 0.001 ? `${money(usd * 10000)} for 10,000` : decimals(2, 6).format(usd))
const amount = (number, unit) => `${decimals(0, number < 10 ? 1 : 0).format(number)} ${unit}`.trimEnd()
const row = (...cells) => `| ${cells.join(' | ')} |`
const table = (head, align, rows) => [row(...head), row(...align), ...rows.map((cells) => row(...cells))].join('\n')
const sum = (all) => all.reduce((total, line) => total + line.usd, 0)

// What every size costs, and what the document says of it, by the name of each of its tables.
export async function cost(root, environment) {
  const assumptions = read(root, 'assumptions')
  const { taken, lists, prices } = read(root, 'prices')
  const assumed = (size) => Object.fromEntries(Object.entries(assumptions).map(([name, one]) => [name, one[size]]))

  const costs = []
  for (const size of sizes) costs.push(lines(await environment.plan(size), assumed(size)))
  const wanted = [...asked(costs).keys()]
  const missing = wanted.filter((name) => !prices[name])
  const spare = Object.keys(prices).filter((name) => !wanted.includes(name))
  if (missing.length > 0) throw new Error(`no price of ${missing.join(', ')}: make cloud-prices takes it from the public list`)
  if (spare.length > 0) throw new Error(`nothing asks for the price of ${spare.join(', ')}: make cloud-prices takes only the ones that are`)
  for (const line of costs.flat()) {
    const one = prices[key(line.price)]
    if (one.unit !== line.unit) throw new Error(`${line.piece}, ${line.what}: counted in ${line.unit}, and its price is by ${one.unit}`)
    Object.assign(line, { each: one.usd, usd: one.usd * line.amount })
  }

  const day = (month, size) => (month * 24) / assumptions.hours[size]
  const total = Object.fromEntries(sizes.map((size, index) => [size, sum(costs[index])]))
  const byPiece = (size) => {
    const pieces = Map.groupBy(costs[sizes.indexOf(size)], (line) => line.piece)
    const dearest = (one, other) => other.usd - one.usd
    return [...pieces].map(([piece, its]) => ({ piece, its: its.toSorted(dearest), usd: sum(its) })).sort(dearest)
  }
  const less = (size) => (one, other) => {
    const month = ([count, price]) => count * assumptions.hours[size] * prices[key(price)].usd
    return `$${money(month(one) - month(other))}`
  }
  const title = (size) => size[0].toUpperCase() + size.slice(1)

  const tables = {
    'cost-summary': table(
      ['Size', 'A month', 'A day', 'Of the month, by use'],
      ['---', '---:', '---:', '---:'],
      sizes.map((size, index) => [title(size), `$${money(total[size])}`, `$${money(day(total[size], size))}`, `$${money(sum(costs[index].filter((line) => line.assumed)))}`]),
    ),
    ...Object.fromEntries(
      sizes.map((size) => [
        `cost-${size}`,
        table(
          ['What', 'How much a month', 'Price of each', 'A month'],
          ['---', '---:', '---:', '---:'],
          [
            ...byPiece(size).flatMap(({ piece, its, usd }) => [
              [`**${piece}**`, '', '', `**${money(usd)}**`],
              ...its.map((line) => [line.what, amount(line.amount, line.unit), each(line.each), money(line.usd)]),
            ]),
            ['**All of it**', '', '', `**${money(total[size])}**`],
          ],
        ),
      ]),
    ),
    'cost-heaviest': table(
      ['Size', 'Piece', 'A month', 'Of the whole', 'What would make it cheaper'],
      ['---', '---', '---:', '---:', '---'],
      sizes.flatMap((size) =>
        byPiece(size)
          .slice(0, 3)
          .map(({ piece, usd }) => {
            if (!cheaper[size][piece]) throw new Error(`nobody has said what would make ${piece} cheaper in the ${size} size: deploy/cloud/pieces.mjs`)
            return [title(size), piece, `$${money(usd)}`, `${whole((usd / total[size]) * 100)} %`, cheaper[size][piece].say(less(size))]
          }),
      ),
    ),
    'cost-assumptions': table(
      ['Each month', ...sizes.map(title), 'Why'],
      ['---', '---:', '---:', '---'],
      Object.values(assumptions).map((one) => [one.what, ...sizes.map((size) => amount(one[size], one.unit)), one.why]),
    ),
    'cost-prices': table(
      [`List, as it was on ${taken}`, 'Published'],
      ['---', '---'],
      Object.entries(lists).map(([service, list]) => [`[${service}](${list.address})`, list.published]),
    ),
  }
  return { total, tables, day: Object.fromEntries(sizes.map((size) => [size, day(total[size], size)])) }
}

// The document with its tables as they are now.
export function written(root, tables, file = document) {
  const text = readFileSync(`${root}/${file}`, 'utf8')
  return Object.entries(tables).reduce((now, [name, lines]) => {
    const [before, rest, ...more] = now.split(`<!-- ${name}:start -->\n`)
    const [inside, after, ...others] = rest?.split(`<!-- ${name}:end -->`) ?? []
    if (after === undefined || more.length + others.length > 0) throw new Error(`${file} must hold <!-- ${name}:start --> and <!-- ${name}:end --> once each`)
    return `${before}<!-- ${name}:start -->\n${lines}\n<!-- ${name}:end -->${after}`
  }, text)
}

// What the document says that is no longer so.
export function differences(root, tables, file = document) {
  const now = written(root, tables, file).split('\n')
  const said = readFileSync(`${root}/${file}`, 'utf8').split('\n')
  return said.filter((line) => !now.includes(line)).map((line) => `${file} says: ${line}`).concat(now.filter((line) => !said.includes(line)).map((line) => `and it would be: ${line}`))
}

// The documents the tables are written in: the English, and its Spanish once it is there, with the same tables in Spanish.
const documents = (root, tables) => [
  { file: document, tables },
  ...(existsSync(`${root}/${spanish}`) ? [{ file: spanish, tables: spanishTables(tables) }] : []),
]

// A warning when the prices are old.
export function old(root, today) {
  const { taken } = read(root, 'prices')
  const days = Math.floor((today - new Date(taken)) / 86_400_000)
  return days > daysGood ? `the cloud's prices were taken ${days} days ago, on ${taken}, and are good for ${daysGood}: make cloud-prices takes today's, and make cloud-cost writes what they come to` : undefined
}

if (import.meta.main) {
  const today = process.argv.find((option) => option.startsWith('--today='))?.slice('--today='.length)
  const environment = new Environment('/repository', '/work/data')
  await environment.init()
  const { total, day, tables } = await cost('/repository', environment)

  console.log('== cloud: cost')
  for (const size of sizes) console.log(`   ${size}: about $${whole(total[size])} a month, $${money(day[size])} a day`)
  if (process.argv.includes('--check')) {
    for (const { file, tables: its } of documents('/repository', tables)) {
      const found = differences('/repository', its, file)
      if (found.length === 0) console.log(`   ${file} says so too`)
      else console.error(`   NOT: ${file} says what the code and the prices come to (make cloud-cost writes it)\n${found.map((line) => `      ${line}`).join('\n')}`)
      if (found.length > 0) process.exitCode = 1
    }
  } else {
    for (const { file, tables: its } of documents('/repository', tables)) {
      writeFileSync(`/repository/${file}`, written('/repository', its, file))
      console.log(`   ${file}: its tables are written`)
    }
  }
  const warning = old('/repository', today ? new Date(today) : new Date())
  // In the CI, where a warning on the run's page is seen and a line of a log is not.
  if (warning) console.log(`${process.env.GITHUB_ACTIONS ? '::warning title=The prices of the cloud::' : '   WARNING: '}${warning}`)
}

// make cloud-prices (docs/operations/cloud-cost.md, ADR 254), inside the container of the cloud's checks: from the lists
// deploy/cloud/prices.sh downloaded into the build folder, the prices the cost of the two sizes asks for and no other,
// each with the row it came from, the day it took effect and the address of its list, into deploy/cloud/prices.json.
import { createReadStream, readFileSync, statSync, writeFileSync } from 'node:fs'
import { createInterface } from 'node:readline'
import { asked, key, lines, region } from './pieces.mjs'
import { Environment, sizes } from './terraform.mjs'

const address = 'https://pricing.us-east-1.amazonaws.com/offers/v1.0/aws'

// The lists' units, as the cost says them.
const units = {
  ...{ Hrs: 'hours', Hours: 'hours', hours: 'hours', 'vCPU-Hours': 'processor-hours', 'LCU-Hrs': 'unit-hours' },
  ...{ GB: 'GB', 'GB-Mo': 'GB a month', Keys: 'keys', Secrets: 'secrets', Requests: 'requests', 'API Requests': 'requests' },
}

// A line of a list: its fields are in quotes and separated by commas, and the empty ones have no quotes.
function fields(line) {
  return Array.from(line.matchAll(/(?:^|,)(?:"((?:[^"]|"")*)"|([^,]*))/g), ([, quoted, bare]) => quoted?.replaceAll('""', '"') ?? bare)
}

// The prices of one list, which says what it is in its first five lines and names its columns in the sixth.
async function read(service, wanted) {
  const file = `/work/prices/${service}.csv`
  const about = {}
  const found = new Map(wanted.map((price) => [key(price), []]))
  let columns
  for await (const line of createInterface({ input: createReadStream(file) })) {
    if (!columns) {
      const [name, value] = fields(line)
      if (name === 'SKU') columns = fields(line)
      else about[name] = value
      continue
    }
    if (!wanted.some((price) => line.includes(`"${price.usage}"`))) continue
    const row = Object.fromEntries(fields(line).map((value, index) => [columns[index], value]))
    // The price on demand, and the first step of the ones that go down with the use.
    if (row.TermType !== 'OnDemand' || row.StartingRange !== '0' || row.Currency !== 'USD') continue
    found.get(key({ service, usage: row.usageType, operation: row.operation }))?.push(row)
  }
  const list = { published: about['Publication Date'].slice(0, 10), address: `${address}/${service}/${about.Version}/${region}/index.csv` }
  const prices = [...found].map(([name, rows]) => {
    if (rows.length !== 1) throw new Error(`${name}: ${rows.length} rows of its list, and not one: ${rows.map((row) => row.PriceDescription).join('; ')}`)
    const [row] = rows
    if (!units[row.Unit]) throw new Error(`${name}: its list charges by ${row.Unit}, which nobody has said how to say`)
    return [name, { usd: Number(row.PricePerUnit), unit: units[row.Unit], says: row.PriceDescription, sku: row.SKU, since: row.EffectiveDate, list: service }]
  })
  return { list, prices, taken: statSync(file).mtime.toISOString().slice(0, 10) }
}

const assumptions = JSON.parse(readFileSync('/repository/deploy/cloud/assumptions.json', 'utf8'))
const environment = new Environment('/repository', '/work/data')
await environment.init()
const costs = []
for (const size of sizes) costs.push(lines(await environment.plan(size), Object.fromEntries(Object.entries(assumptions).map(([name, each]) => [name, each[size]]))))

const lists = {}
const prices = []
const taken = []
for (const [service, wanted] of Map.groupBy(asked(costs).values(), (price) => price.service)) {
  const one = await read(service, wanted)
  lists[service] = one.list
  prices.push(...one.prices)
  taken.push(one.taken)
}
const sorted = (entries) => Object.fromEntries(entries.toSorted(([one], [other]) => (one < other ? -1 : 1)))
const kept = { taken: taken.toSorted()[0], region, lists: sorted(Object.entries(lists)), prices: sorted(prices) }
writeFileSync('/repository/deploy/cloud/prices.json', `${JSON.stringify(kept, null, 2)}\n`)
console.log(`deploy/cloud/prices.json: ${prices.length} prices of ${Object.keys(lists).length} lists, downloaded on ${kept.taken}`)

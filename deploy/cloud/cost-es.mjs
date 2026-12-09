// The tables of the cloud's cost in Spanish (docs/es/operations/cloud-cost.md, ADR 254, 282): the same tables as the
// English, from the same plan and prices, each cell said by its shape. The code and the numbers of a cell are taken out,
// its shape is said in Spanish, and its numbers are written as Colombia writes them; a dollar amount is written as USD and
// a date in full. A shape that is not here stops the command: whoever adds a cell to the English says it in Spanish too.

// The shapes, with {code} for what is code and {n} for a number, and a dollar sign where the English has one.
const SHAPES = {
  // The headings.
  Size: 'Tamaño',
  'A month': 'Al mes',
  'A day': 'Al día',
  'Of the month, by use': 'Del mes, por uso',
  What: 'Qué',
  'How much a month': 'Cuánto al mes',
  'Price of each': 'Precio de cada uno',
  Piece: 'Pieza',
  'Of the whole': 'Del total',
  'What would make it cheaper': 'Qué la haría más barata',
  'Each month': 'Cada mes',
  Why: 'Por qué',
  'List, as it was on {n}-{n}-{n}': 'Lista, tal como estaba el {date}',
  Published: 'Publicada',
  // The sizes, and the pieces.
  Small: 'Pequeño',
  Production: 'Producción',
  Nodes: 'Nodos',
  Kubernetes: 'Kubernetes',
  Kafka: 'Kafka',
  PostgreSQL: 'PostgreSQL',
  'Way in': 'Entrada',
  'Way out': 'Salida',
  Traffic: 'Tráfico',
  'Keys and secrets': 'Claves y secretos',
  Images: 'Imágenes',
  Logs: 'Registros',
  'All of it': 'Todo',
  // What is charged.
  '{n} machines {code}': '{n} máquinas {code}',
  'Their disks, of {n} GB': 'Sus discos, de {n} GB',
  'Their processors, above their share': 'Sus procesadores, por encima de su parte',
  'The control plane': 'El plano de control',
  '{code}, in two zones': '{code}, en dos zonas',
  '{code}, in one zone': '{code}, en una zona',
  'Its disk, in each zone': 'Su disco, en cada zona',
  'Its disk': 'Su disco',
  'Its copies, beyond what is free': 'Sus copias, más allá de lo gratuito',
  '{n} brokers {code}': '{n} brókeres {code}',
  'The load balancer': 'El balanceador de carga',
  'A public address in each zone': 'Una dirección pública en cada zona',
  'What it carries': 'Lo que transporta',
  '{n} NAT gateway': '{n} puerta de enlace NAT',
  '{n} NAT gateways': '{n} puertas de enlace NAT',
  'What goes through': 'Lo que pasa por ellas',
  'A public address for each': 'Una dirección pública para cada una',
  'To the internet': 'Hacia internet',
  'Between zones, out of one and into the other': 'Entre zonas, al salir de una y al entrar en la otra',
  Keys: 'Claves',
  'What is asked of them': 'Lo que se les pide',
  Secrets: 'Secretos',
  'How often they are read': 'Cuántas veces se leen',
  'What the registry keeps': 'Lo que guarda el registry',
  "The control plane's": 'Los del plano de control',
  "The database's": 'Los de la base de datos',
  "Kafka's": 'Los de Kafka',
  'Kept {n} days': 'Guardados {n} días',
  "The network's connections": 'Las conexiones de la red',
  'The connections, kept {n} days': 'Las conexiones, guardadas {n} días',
  // How much, and at what price.
  '{n}': '{n}',
  '${n}': 'USD {n}',
  '{n} %': '{n} %',
  '{n} hours': '{n} horas',
  '{n} GB': '{n} GB',
  '{n} GB a month': '{n} GB al mes',
  '{n} processor-hours': '{n} horas de procesador',
  '{n} unit-hours': '{n} horas de unidad',
  '{n} keys': '{n} claves',
  '{n} requests': '{n} solicitudes',
  '{n} secrets': '{n} secretos',
  '{n} for {n}': '{n} por cada {n}',
  // What would make the heaviest pieces cheaper.
  'Three machines {code} in place of two {code}: ${n} less.': 'Tres máquinas {code} en lugar de dos {code}: USD {n} menos.',
  'Nothing but turning it off: the control plane has one price, whatever its size.':
    'Nada, salvo apagarlo: el plano de control tiene un solo precio, sea cual sea su tamaño.',
  'A Kafka in the cluster, as on the laptop: with one copy of each event and nobody at AWS to look after it.':
    'Un Kafka en el clúster, como en el portátil: con una sola copia de cada evento y sin nadie en AWS que lo cuide.',
  "The small size's brokers, {code}: ${n} less, with a processor that is shared.":
    'Los brókeres del tamaño pequeño, {code}: USD {n} menos, con un procesador compartido.',
  'One zone in place of two: ${n} less, and half of the disk; a zone that failed would stop the payments until a copy was restored in another.':
    'Una zona en lugar de dos: USD {n} menos, y la mitad del disco; una zona que fallara detendría los pagos hasta que se restaurara una copia en otra.',
  'Arm machines, {code}: ${n} less; the images are built for x{n}-{n} and would have to be built for both.':
    'Máquinas Arm, {code}: USD {n} menos; las imágenes se construyen para x{n}-{n} y habría que construirlas para las dos.',
  // What is assumed (deploy/cloud/assumptions.json).
  'The time it is on': 'El tiempo que está encendido',
  "The whole month: a year's hours, by twelve.": 'El mes entero: las horas de un año, entre doce.',
  'Sent to the internet': 'Lo que se envía a internet',
  'The small one, a few people looking at the panel. The production one, a payment a second, day and night ({n} million), with some {n} kB of answers and webhooks for each.':
    'El pequeño, unas pocas personas mirando el panel. El de producción, un pago por segundo, de día y de noche ({n} millones), con unos {n} kB de respuestas y de webhooks por cada uno.',
  'Through the NAT gateways': 'Por las puertas de enlace NAT',
  "The webhooks, and what the nodes ask AWS's own services; the images' layers do not go that way.":
    'Los webhooks, y lo que los nodos les piden a los servicios propios de AWS; las capas de las imágenes no van por ahí.',
  'From one zone to another': 'De una zona a otra',
  'What the services, the database, Kafka and the observability say to each other across zones. It is charged where it leaves and again where it arrives.':
    'Lo que los servicios, la base de datos, Kafka y la observabilidad se dicen entre zonas. Se cobra donde sale y otra vez donde llega.',
  "The load balancer's capacity units, on average": 'Las unidades de capacidad del balanceador de carga, en promedio',
  'The same traffic as what is sent to the internet: a few people at the panel, or a payment a second.':
    'El mismo tráfico que lo que se envía a internet: unas pocas personas en el panel, o un pago por segundo.',
  'The nodes\' processors above the share a t{n} has': 'Los procesadores de los nodos por encima de la parte que tiene una t{n}',
  "The Java services starting, and two versions at once. The production one's machines have their processors whole.":
    'Los servicios de Java al arrancar, y dos versiones a la vez. Las máquinas del de producción tienen sus procesadores enteros.',
  "The database's copies, beyond what is free": 'Las copias de la base de datos, más allá de lo gratuito',
  "Only what exceeds AWS's free allocation is charged; {n} days of changes are taken to exceed it by as much as the disk.":
    'Solo se cobra lo que pasa de lo que AWS da gratis; se toma que {n} días de cambios lo pasan en tanto como el disco.',
  "The control plane's logs": 'Los registros del plano de control',
  'All five kinds, the audit among them, which is most of it.': 'Los cinco tipos, entre ellos la auditoría, que es la mayor parte.',
  "The database's logs": 'Los registros de la base de datos',
  'The connections, the disconnections and the errors.': 'Las conexiones, las desconexiones y los errores.',
  "Kafka's logs": 'Los registros de Kafka',
  'What its brokers say of themselves; the events are not there.': 'Lo que sus brókeres dicen de sí mismos; los eventos no están ahí.',
  "The record of the network's connections": 'El registro de las conexiones de la red',
  'A line for each connection, every ten minutes, whether it was accepted or not.':
    'Una línea por cada conexión, cada diez minutos, la hayan aceptado o no.',
  'The images kept': 'Las imágenes guardadas',
  "The tools' and a few versions of the product's.": 'Las de las herramientas y unas pocas versiones de las del producto.',
  'Requests to the keys': 'Solicitudes a las claves',
  'Each time something encrypted is opened: a disk, a Secret, a file of logs.':
    'Cada vez que se abre algo cifrado: un disco, un Secret, un archivo de registros.',
  'Requests to the secrets': 'Solicitudes a los secretos',
  'Terraform at each change, and Kafka for its users.': 'Terraform en cada cambio, y Kafka para sus usuarios.',
}

const MONTHS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre']

/** A number as the English tables write it (1,460.5), as Colombia writes it (1.460,5), with the same decimals. */
function number(english) {
  const [whole, decimals] = english.replaceAll(',', '').split('.')
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.')
  return decimals === undefined ? grouped : `${grouped},${decimals}`
}

/** A date in full: 6 de diciembre de 2026. */
const date = ([year, month, day]) => `${Number(day)} de ${MONTHS[Number(month) - 1]} de ${year}`

const NUMBER = /\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?/g
const CODE = /`[^`]*`/g

/** A cell of the English tables, in Spanish. */
export function cell(english) {
  if (english === '' || english === '---' || english === '---:') return english
  const bold = /^\*\*(.*)\*\*$/.exec(english)
  if (bold) return `**${cell(bold[1])}**`
  const link = /^\[([^\]]+)\]\(([^)]+)\)$/.exec(english)
  if (link) return english
  if (/^\d{4}-\d{2}-\d{2}$/.test(english)) return date(english.split('-'))
  const codes = english.match(CODE) ?? []
  const withoutCode = english.replace(CODE, '{code}')
  const numbers = withoutCode.match(NUMBER) ?? []
  const shape = withoutCode.replace(NUMBER, '{n}')
  const spanish = SHAPES[shape]
  if (spanish === undefined) throw new Error(`deploy/cloud/cost-es.mjs does not say in Spanish the cell: ${english} (its shape: ${shape})`)
  let code = 0
  let at = 0
  if (spanish.includes('{date}')) return spanish.replace('{date}', date(numbers))
  return spanish.replace(/\{code\}|\{n\}/g, (place) => (place === '{code}' ? codes[code++] : number(numbers[at++])))
}

/** The English tables, by their names, in Spanish. */
export function spanishTables(tables) {
  const row = (line) =>
    `| ${line
      .replace(/^\| /, '')
      .replace(/ \|$/, '')
      .split(' | ')
      .map((one) => cell(one))
      .join(' | ')} |`
  return Object.fromEntries(Object.entries(tables).map(([name, table]) => [name, table.split('\n').map(row).join('\n')]))
}

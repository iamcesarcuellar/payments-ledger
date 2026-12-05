// The mechanical check of the dashboards (ADR 211), against a running stack and its observability container: every
// dashboard of the repository is loaded in Grafana; every panel has a title, a description and a unit; every query of
// every panel names only metrics, labels and values of a label that exist in Prometheus, and answers with data through
// Grafana. It looks at no picture.
// Right after the demo data is loaded, a series appears only at its service's next export, a rate only after two, and a
// recording only at Prometheus's next evaluation: the queries are asked again every five seconds until each holds, up
// to DASHBOARDS_WAIT_SECONDS, and the check fails naming what did not arrive.
// Run by make test-stack after the stack's tests, by make test-dashboards and by the rehearsal of the alerts, in a
// container of the pinned Node image on the stack's network: GRAFANA and PROMETHEUS name the observability container.
import { readdirSync, readFileSync } from "node:fs";

const grafana = process.env.GRAFANA ?? "http://observability:3000";
const prometheus = process.env.PROMETHEUS ?? "http://observability:9090";
const folder = process.env.DASHBOARDS ?? "/dashboards";
const window = Number(process.env.DASHBOARDS_WINDOW_MINUTES ?? "30");
const wait = Number(process.env.DASHBOARDS_WAIT_SECONDS ?? "180");
// Series Prometheus writes only while an alert is pending or firing: a panel may count them, and finds none on a quiet
// stack.
const onlyWhileAlerting = new Set(["ALERTS", "ALERTS_FOR_STATE"]);
// What Grafana puts in a query before sending it, as it would for a panel of this range.
const builtins = { $__rate_interval: "1m", $__interval: "15s", $__range: `${window}m` };

const failures = [];
const fail = (where, what) => failures.push(`${where}: ${what}`);
const pause = (milliseconds) => new Promise((resolve) => setTimeout(resolve, milliseconds));

async function json(url, options = {}) {
  const answer = await fetch(url, { ...options, signal: AbortSignal.timeout(30_000) });
  const text = await answer.text();
  if (!answer.ok) {
    throw new Error(`${options.method ?? "GET"} ${url} answered ${answer.status}: ${text.slice(0, 300)}`);
  }
  return JSON.parse(text);
}

// Waits, asking every two seconds, until Grafana serves every dashboard of the repository.
async function provisioned(expected) {
  const deadline = Date.now() + 120_000;
  let found = [];
  while (Date.now() < deadline) {
    try {
      found = (await json(`${grafana}/api/search?type=dash-db&folderUIDs=payments-ledger`)).map((d) => d.uid);
      if (expected.every((uid) => found.includes(uid))) return;
    } catch {
      // Grafana is still starting.
    }
    await pause(2_000);
  }
  throw new Error(`Grafana did not load every dashboard in 120 s: expected ${expected}, found ${found}`);
}

function panelsOf(dashboard) {
  const all = [];
  for (const panel of dashboard.panels ?? []) {
    if (panel.type === "row") all.push(...(panel.panels ?? []));
    else all.push(panel);
  }
  return all;
}

function expand(expr) {
  return Object.entries(builtins).reduce((text, [name, value]) => text.split(name).join(value), expr);
}

// The selectors of a parsed query, and the labels each aggregation or match groups by with the selectors below it.
function walk(node, selectors, groupings) {
  if (node === null || typeof node !== "object") return [];
  if (Array.isArray(node)) return node.flatMap((child) => walk(child, selectors, groupings));
  const below = [];
  if (node.type === "vectorSelector" || node.type === "matrixSelector") {
    const selector = {
      name: node.name || node.matchers.find((m) => m.name === "__name__")?.value,
      labels: node.matchers.filter((m) => m.name !== "__name__").map((m) => m.name),
      values: node.matchers.filter((m) => m.name !== "__name__" && m.type === "=" && m.value !== "")
        .map((m) => [m.name, m.value]),
    };
    selectors.push(selector);
    below.push(selector);
  }
  for (const [key, child] of Object.entries(node)) {
    if (key !== "matchers" && typeof child === "object") below.push(...walk(child, selectors, groupings));
  }
  const grouped = [...(node.type === "aggregation" ? node.grouping ?? [] : []), ...(node.matching?.labels ?? []),
    ...(node.matching?.include ?? [])];
  if (grouped.length > 0) groupings.push({ labels: grouped, selectors: [...below] });
  return below;
}

// What Prometheus has, asked once per round: a series that was missing may have arrived since the last one.
let labelsOf = new Map();
async function labels(name) {
  if (!labelsOf.has(name)) {
    const since = Math.floor(Date.now() / 1000) - window * 60;
    const found = await json(`${prometheus}/api/v1/labels?match[]=${encodeURIComponent(`{__name__="${name}"}`)}&start=${since}`);
    labelsOf.set(name, new Set(found.data));
  }
  return labelsOf.get(name);
}

// Whether a metric ever took a value of a label in the window: a query that filters by a value nobody sends would answer
// with nothing, or with the zero an "or vector(0)" puts in its place.
let valuesOf = new Map();
async function took(name, label, value) {
  const key = JSON.stringify([name, label, value]);
  if (!valuesOf.has(key)) {
    const since = Math.floor(Date.now() / 1000) - window * 60;
    const selector = `{__name__="${name}",${label}=${JSON.stringify(value)}}`;
    const found = await json(`${prometheus}/api/v1/series?match[]=${encodeURIComponent(selector)}&start=${since}`);
    valuesOf.set(key, found.data.length > 0);
  }
  return valuesOf.get(key);
}

function hasData(answer) {
  return Object.values(answer.results ?? {}).some((result) =>
    (result.frames ?? []).some((frame) => (frame.data?.values ?? []).some((column, index) => index > 0 && column.length > 0)),
  );
}

const names = new Set();
const labelChecks = new Set();
const valueChecks = new Set();

// What does not hold yet in one query: names, labels and values Prometheus does not have, or no data through Grafana.
async function problemsOf({ target, selectors, groupings }) {
  const problems = [];
  for (const selector of selectors) {
    names.add(selector.name);
    if (onlyWhileAlerting.has(selector.name)) continue;
    const known = await labels(selector.name);
    if (known.size === 0) {
      problems.push(`${target.refId} names ${selector.name}, which Prometheus does not have`);
      continue;
    }
    for (const label of selector.labels) {
      labelChecks.add(`${selector.name}/${label}`);
      if (!known.has(label)) problems.push(`${target.refId} filters ${selector.name} by ${label}, a label it does not have`);
    }
    for (const [label, value] of selector.values) {
      if (!known.has(label)) continue;
      valueChecks.add(`${selector.name}/${label}=${value}`);
      if (!(await took(selector.name, label, value))) {
        problems.push(`${target.refId} filters ${selector.name} by ${label}="${value}", a value it never took`);
      }
    }
  }
  for (const grouping of groupings) {
    const metrics = grouping.selectors.filter((s) => !onlyWhileAlerting.has(s.name));
    if (metrics.length === 0) continue;
    for (const label of grouping.labels) {
      const carriers = [];
      for (const selector of metrics) {
        labelChecks.add(`${selector.name}/${label}`);
        if ((await labels(selector.name)).has(label)) carriers.push(selector.name);
      }
      if (carriers.length === 0) problems.push(`${target.refId} groups by ${label}, which none of ${metrics.map((s) => s.name)} has`);
    }
  }
  if (problems.length > 0) return problems;
  const now = Date.now();
  const answer = await json(`${grafana}/api/ds/query`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({
      from: String(now - window * 60_000),
      to: String(now),
      queries: [{ refId: target.refId, datasource: { uid: "prometheus", type: "prometheus" }, expr: target.expr,
        range: target.instant !== true, instant: target.instant === true, intervalMs: 15_000, maxDataPoints: 120 }],
    }),
  });
  return hasData(answer) ? [] : [`${target.refId} answers with no data: ${target.expr}`];
}

const files = readdirSync(folder).filter((file) => file.endsWith(".json"));
const dashboards = files.map((file) => ({ file, model: JSON.parse(readFileSync(`${folder}/${file}`, "utf8")) }));
await provisioned(dashboards.map((d) => d.model.uid));

// The panels as Grafana serves them: their titles, descriptions and units hold or not at once; their queries, once
// Prometheus parses them, wait for their data.
let panels = 0;
const queries = [];
for (const { file, model } of dashboards) {
  const served = (await json(`${grafana}/api/dashboards/uid/${model.uid}`)).dashboard;
  for (const panel of panelsOf(served)) {
    panels += 1;
    const where = `${file} "${panel.title ?? ""}"`;
    if (!panel.title?.trim()) fail(where, "a panel without a title");
    if (!panel.description?.trim()) fail(where, "a panel without a description");
    if (!panel.fieldConfig?.defaults?.unit?.trim()) fail(where, "a panel without a unit");
    const targets = (panel.targets ?? []).filter((target) => !target.hide);
    if (targets.length === 0) fail(where, "a panel without a query");
    for (const target of targets) {
      const datasource = target.datasource?.uid ?? panel.datasource?.uid;
      if (datasource !== "prometheus") {
        fail(where, `a query of the data source ${datasource}: the dashboards read Prometheus`);
        continue;
      }
      let tree;
      try {
        tree = (await json(`${prometheus}/api/v1/parse_query?query=${encodeURIComponent(expand(target.expr ?? ""))}`)).data;
      } catch (refused) {
        fail(where, `Prometheus does not parse ${target.refId}: ${refused.message}`);
        continue;
      }
      const selectors = [];
      const groupings = [];
      walk(tree, selectors, groupings);
      queries.push({ where, target, selectors, groupings });
    }
  }
}

const started = Date.now();
const deadline = started + wait * 1000;
let pending = queries;
let problems = new Map();
for (;;) {
  labelsOf = new Map();
  valuesOf = new Map();
  const found = new Map();
  for (const query of pending) {
    const its = await problemsOf(query);
    if (its.length > 0) found.set(query, its);
  }
  pending = [...found.keys()];
  problems = found;
  if (pending.length === 0 || Date.now() >= deadline) break;
  await pause(5_000);
}
const waited = Math.round((Date.now() - started) / 1000);
for (const query of pending) {
  for (const problem of problems.get(query)) fail(query.where, `${problem} (still so after ${waited} s)`);
}

if (failures.length > 0) {
  console.log(`The dashboards do not hold against the stack (${failures.length}):`);
  for (const failure of failures) console.log(`  ${failure}`);
  process.exit(1);
}
console.log(`  dashboards checked against the stack: ${dashboards.length} dashboards, ${panels} panels, ${queries.length} queries, `
  + `each with a title, a description, a unit and data; ${names.size} metrics, ${labelChecks.size} metric labels and ${valueChecks.size} `
  + `values of a label named, all in Prometheus; every query held ${waited} s after the check began`);

# 189. Un inventario de componentes, cotejado con las licencias

[English](../../adr/0189-an-inventory-of-components-checked-against-the-licences.md) <!-- source: sha256 6f9487466be12689 -->

- Estado: aceptada; modifica [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Fecha: 3 de diciembre de 2026

## Contexto

NOTICE listaba los archivos de terceros del repositorio y las herramientas de las comprobaciones, y `make audit`
buscaba entre las dependencias licencias que obligan (ADR 150), pero nada decía qué lleva cada imagen una vez
construida: los paquetes de su base, el entorno de ejecución de Java, las librerías de cada servicio, los paquetes del
bundle del panel. Quien corre una imagen, y quien tiene que responder si una vulnerabilidad publicada mañana la toca,
necesitan esa lista en un formato estándar, y las propias imágenes tienen que cumplir las licencias de lo que
distribuyen.

## Opciones consideradas

1. SPDX, escrito por Trivy.
2. CycloneDX, escrito por Trivy.
3. Otra herramienta para el inventario (Syft) junto a Trivy para la auditoría.

## Decisión

La opción 2: CycloneDX 1.7 en JSON, escrito por el Trivy que ya corre en la auditoría (fijado en `compose.yaml`).

- **`make sbom`** escribe en `target/sbom`, que git ignora, un inventario por cada imagen que construye este proyecto
  y uno del repositorio. Las imágenes se construyen con el comando que usan las pilas, se guardan en archivos y Trivy
  las lee sin conexión, nunca a través del socket de Docker. El del repositorio lista las dependencias del backend,
  tal como las declaran sus poms, y las del panel, desde su lockfile, incluidas las de su compilación y sus pruebas.
- **Lo que Trivy no puede ver se agrega, y lo dice.** El entorno de ejecución de Java que hace `jlink` no tiene una
  base de datos de paquetes que lo nombre: `make sbom` lo agrega al inventario de cada imagen Java, leído del archivo
  release del entorno de ejecución, donde la construcción escribe quién construyó el JDK a partir del cual se enlazó
  y su versión completa, con una propiedad que dice que se agregó de esta forma. El bundle del panel no tiene
  `node_modules`: su imagen conserva el `package.json` de cada paquete (ADR 188), donde Trivy lo encuentra con su
  versión.
- **Cotejados con las licencias.** La comprobación `inventory` de `make audit` escribe los inventarios y los compara
  con la lista de NOTICE de los paquetes de las imágenes (tipo, nombre y licencia, sin versiones): cada paquete que
  se encuentra en una imagen, salvo los módulos propios del proyecto, tiene su línea, y cada línea nombra un paquete
  que lleva alguna imagen, así que agregar, quitar o renombrar uno cambia la lista en el mismo commit. Cada licencia
  de esa lista que pide más que conservar un aviso (la EPL, la LGPL, la GPL con la excepción de Classpath, y
  cualquier otra que no esté nombrada como de solo aviso) tiene su excepción en `.trivyignore.yaml`, con su motivo y
  su fecha de revisión (ADR 182). Una licencia se lee de la declaración propia de cada paquete; donde un paquete
  ofrece una elección (OR), basta con una opción que pase.
- **Guardados.** El trabajo de la auditoría del CI guarda por treinta días los inventarios que escribió, como un
  artefacto de su ejecución.

CycloneDX en vez de SPDX: los dos son estándares y Trivy escribe los dos; CycloneDX lleva las URL de paquete, las
licencias y las propiedades de los componentes en un solo formato que la comparación lee con unas pocas líneas de
`awk`, y la atestación de la versión publicada lo acepta (ADR 194).

## Consecuencias

- Un inventario dice lo que una herramienta encontró en una imagen el día en que corrió. No es una certificación, ni
  una promesa de que nada en la imagen sea vulnerable.
- Una dependencia nueva de un servicio o del bundle del panel hace fallar la auditoría hasta que NOTICE tenga su
  línea y, si su licencia pide más que un aviso, hasta que se escriba su excepción.
- Las imágenes llevan sus avisos: el de cada librería Java, dentro de su jar; el del entorno de ejecución de Java,
  bajo su carpeta `legal`; y los de los paquetes del panel, bajo `/usr/share/licenses/web`.

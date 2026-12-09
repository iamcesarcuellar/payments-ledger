# 258. Las cifras, sus datos en bruto y la ficha de la máquina

[English](../../adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md) <!-- source: sha256 ef3b98106da7f9ed -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Una cifra en un documento no dice nada sin dónde, cuándo y cómo se midió, y se vuelve falsa el día en que
cambia el código o la máquina. Los datos en bruto de una corrida completa de la carga ocupan 20 MB, comprimidos.

## Opciones consideradas

1. Solo las cifras, escritas a mano en el documento.
2. Los datos en bruto de cada corrida, en el repositorio.
3. Un resumen de cada corrida publicada en el repositorio, con las huellas de sus datos en bruto; las cifras
   y las gráficas del documento, escritas por un script a partir de esos resúmenes; y una comprobación que falla
   cuando el documento dice una cifra que esos resúmenes no dicen.

## Decisión

La opción 3.

- **La ficha de la máquina** (`make machine`): el procesador, la memoria, el disco, el sistema, Docker y
  los límites de cada contenedor de este proyecto; de lo demás que corre la máquina, solo cuántos contenedores,
  la memoria que ocupan y los procesadores que toman. Cada corrida guarda una, tomada cuando empieza.
- **Cada corrida deja todo en `target/load` o `target/chaos`**: cada solicitud que anotó k6, lo que hicieron
  cada contenedor y la base de datos en cada segundo, el resumen propio de k6, las comprobaciones y las
  invariantes. Git lo ignora.
- **Un salto del reloj de la máquina se descuenta de cada tiempo.** El reloj de una máquina virtual puede ir
  lento durante horas, y adelantarse un segundo cada medio minuto: lo que estuviera en curso contaría ese
  segundo como suyo. Con cada muestra, una corrida anota lo que decía el reloj y cuánto tiempo llevaba encendida
  la máquina, que no salta; lo que uno avanzó más que el otro se descuenta (`deploy/load/clock.mjs`), y las
  cifras de cada corrida dicen cuánto fue.
- **Lo que publica un documento se guarda** en `docs/performance/data`, una carpeta por cada conjunto de
  corridas: el `figures.json` de cada escenario, calculado a partir de los datos en bruto, y la ficha. Los de la
  carga llevan el SHA-256 de los archivos en bruto de los que salen: las solicitudes, y lo que hicieron los
  contenedores y la base de datos.
- **Las cifras, las tablas y las gráficas de los documentos las escribe `make figures`**
  (`deploy/load/document.mjs`) a partir de esa carpeta, y `make lint` falla cuando un documento dice una que los
  datos no dan. Cualquier otro número de su prosa debe estar en una lista que diga que es dado: lo que se le pidió
  hacer a una corrida, o un parámetro, nunca lo que midió.

## Consecuencias

- Cada cifra del documento tiene su corrida, su fecha, su commit y el comando que la repite; una cifra que
  nadie puede volver a calcular no se puede escribir.
- Los datos en bruto de una corrida publicada duran solo lo que dure la máquina que los hizo: sus huellas
  dicen si una copia es la misma, no dónde está.
- Un reloj que va lento entre sus saltos sigue lento en las cifras: dan cada tiempo más corto en esa misma
  medida, y el documento dice en cuánto.
- Una corrida en otra máquina da otras cifras: son mediciones, no promesas.

# 254. El costo, a partir del plan y de tarifas públicas

[English](../../adr/0254-the-cost-from-the-plan-and-public-prices.md) <!-- source: sha256 93cd78418f1f683b -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 6 de diciembre de 2026

## Contexto

Lo que costaría el entorno de nube es parte de su diseño: eligió la región (ADR 241) y los tamaños (ADR 251). Una cifra
digitada en un documento queda mal en cuanto cambia el código, y nadie puede saber de dónde salió. Las herramientas que
calculan una a partir del código de Terraform piden una cuenta de usuario o una clave.

## Opciones consideradas

1. La calculadora de AWS, a mano, con un enlace a la estimación.
2. Una herramienta con una clave propia.
3. Los recursos del plan de las pruebas (ADR 253), por las tarifas de las listas públicas de AWS, con código de este
   repositorio.

## Decisión

La opción 3.

- **Lo que hay** sale del plan de cada tamaño. `deploy/cloud/pieces.mjs` dice qué cobra AWS por cada tipo de recurso, y
  cuáles no cuestan nada; un tipo que no conoce es un error.
- **Las tarifas** salen de las listas que publica AWS, que no piden nada. `make cloud-prices` las descarga a la carpeta
  de compilación y guarda en `deploy/cloud/prices.json` solo las filas que se usan, cada una con su número, su fecha y
  la dirección de su lista.
- **El uso** (tráfico, registros, copias) se supone, en `deploy/cloud/assumptions.json`, con su razón.
- **El documento**, [el costo](../operations/cloud-cost.md), tiene sus tablas escritas por `make cloud-cost`.
  `make lint` las calcula otra vez y falla cuando el documento dice otra cosa.
- **Las tarifas envejecen**: después de 180 días `make lint` avisa, y en el CI el aviso queda en la página de la
  ejecución. No falla: una tarifa vieja no es razón para detener un cambio.

## Consecuencias

- Cualquiera puede repetir la cifra, y ver de qué filas está hecha.
- Es una estimación, con las tarifas de un día, sin impuestos ni descuentos. No es una cotización.
- Lo que depende del uso se supone, y nada aquí lo ha medido.
- Un tipo de recurso nuevo cuesta unas pocas líneas más que su Terraform.

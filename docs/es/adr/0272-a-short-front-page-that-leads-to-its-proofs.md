# 272. Una portada corta que lleva a sus evidencias

[English](../../adr/0272-a-short-front-page-that-leads-to-its-proofs.md) <!-- source: sha256 b11b039dfba74663 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md),
  [ADR 149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md),
  [ADR 151](0151-example-documents-and-mobiles-in-ranges-set-apart.md),
  [ADR 153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) y
  [ADR 185](0185-a-second-factor-other-providers-and-password-recovery-wait.md)
- Fecha: 8 de diciembre de 2026

## Contexto

El README había crecido con cada cambio, hasta más de cinco mil palabras: qué hace el producto, cómo corre, cómo se
prueba, se opera, se mide y se protege, y qué se simula. Quien tenía dos minutos no encontraba ni qué es ni por qué
mirarlo. Y nadie podía hacer que tanto texto siguiera siendo cierto: releído afirmación por afirmación frente al
código, unas treinta ya no eran exactamente así.

## Opciones consideradas

1. Dejarlo así, con una tabla de contenido.
2. Un sitio de documentación, aparte del repositorio.
3. Una portada corta, con el detalle en `docs/`, y comprobaciones que mantienen lo que dice atado al repositorio.

## Decisión

La opción 3.

- **Lo que tiene**, en este orden: qué es el producto; qué vale la pena mirar en él, cada cosa con una cifra o un
  hecho y el enlace a su evidencia; cómo verlo funcionar; qué no es; la arquitectura; cómo circula el dinero; qué
  garantiza y cómo se comprueba cada cosa; cómo se opera; qué se midió; y el mapa del repositorio y de sus documentos.
- **Se lee en cinco minutos**: 1.250 palabras como mucho.
- **Un número lleva su fuente.** Su párrafo, su ítem o su fila enlaza el lugar de donde viene. Uno que se midió va
  además entre las marcas que se comparan con los datos
  ([ADR 258](0258-the-figures-their-raw-data-and-the-machines-sheet.md)); cualquier otro se lista como dado, como en
  los documentos de las mediciones.
- **Lo que nombra existe**: los targets de make (en cada documento, salvo en estas actas de decisión), y las
  direcciones y los puertos de la pila local.
- **Sus imágenes** tienen su texto, y salen de este repositorio. La única insignia es la del CI, que dibuja el propio
  GitHub.
- **Los dibujos** de `docs/drawings` son SVG escritos a mano: livianos, con sus textos como texto, con un tema oscuro,
  y sin correr ni cargar nada.
- **La tabla de la cobertura** está en [Pruebas](../testing.md#cobertura); `make coverage` escribe en la portada el
  total del núcleo del dinero.

`make lint` (`front-page` y `figures`) comprueba lo que un script puede ver de esto: no lo que tiene la página, ni en
qué orden, ni la línea de la cobertura.

## Consecuencias

- La portada no puede crecer: para que algo entre, algo sale.
- Si un cambio quita un comando, un puerto o una cifra que nombra la portada, lo dice `make lint`, no un lector.
- Las comprobaciones ven si un número tiene un enlace al lado, no si la frase que lo rodea es cierta: eso le sigue
  tocando a quien la escribe.
- Lo que una decisión anterior dice que está en el README puede estar ahora en `docs/`: la
  [hoja de ruta](../roadmap.md) (ADR 185), [lo que se simula](../simulators.md) (ADR 34, 151 y 153) y
  [lo que hace el producto](../product.md) (ADR 81).

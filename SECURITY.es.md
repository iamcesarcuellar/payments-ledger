# Política de seguridad

[English](SECURITY.md) <!-- source: sha256 56461413dba5ca10 -->

Cómo reportar una vulnerabilidad, y qué cubre este repositorio, para quien encuentre una.

## Reportar una vulnerabilidad

Reporta una vulnerabilidad en privado, por el reporte privado de vulnerabilidades de GitHub: abre la pestaña
**Security** del repositorio y elige **Report a vulnerability**. Por favor, no abras un issue público, un pull request
ni una discusión sobre ella.

Di qué encontraste y dónde (un archivo, un endpoint, una imagen, un flujo del CI), y cómo reproducirlo.

## Qué es este repositorio

La primera versión del proyecto es la 1.0.0, y nunca ha corrido en producción. Corre contra simuladores propios, con
datos sintéticos: nada en él se conecta con un riel de pagos, un banco o una institución reales. Se reciben reportes
sobre la última versión y la rama `main`: el código, sus dependencias, las imágenes que construye y publica, su archivo
de compose y su CI.

## Qué está cubierto, y qué no

[docs/security](docs/es/security/README.md) reúne el modelo de amenazas, cada control con la prueba que falla cuando se
quita el control, y lo que el producto guarda sobre las personas. El modelo de amenazas enumera lo que no cubre, y
termina con [lo que debe agregar quien opere el producto](docs/es/security/threat-model.md#lo-que-debe-agregar-quien-opere-el-producto-de-verdad).
La API propia del riel y del banco simulados no tiene autenticación, a propósito: es una herramienta para la pila local
y para las demostraciones ([ADR 34](docs/es/adr/0034-the-simulated-rail.md),
[ADR 247](docs/es/adr/0247-the-way-in-is-a-network-load-balancer.md)), y [el código de la nube](docs/es/operations/cloud.md),
que nunca se ha aplicado, la incluye en sus dos tamaños, donde la alcanza quien pueda abrir el panel.

Cómo se trata un hallazgo en las dependencias, en las imágenes o en el escaneo de la pila, y cuándo uno rompe el CI,
está en el [ADR 182](docs/es/adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md), con el
[ADR 183](docs/es/adr/0183-a-passive-scan-of-the-stack-under-test.md) para el escaneo y el
[ADR 187](docs/es/adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) para las bases de las imágenes.

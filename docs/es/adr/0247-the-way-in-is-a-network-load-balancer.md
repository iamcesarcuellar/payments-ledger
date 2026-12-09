# 247. La vía de entrada es un balanceador de carga de red

[English](../../adr/0247-the-way-in-is-a-network-load-balancer.md) <!-- source: sha256 976f2d8127edc51c -->

- Estado: aceptada; modifica [ADR 34](0034-the-simulated-rail.md), [ADR 47](0047-panel-and-simulator.md) y
  [ADR 201](0201-an-https-entrance-of-the-environments-own.md)
- Fecha: 6 de diciembre de 2026

## Contexto

En el clúster local, la entrada es un servidor web dentro del clúster, en un puerto del nodo, con un certificado propio
del entorno (ADR 201). En una nube necesita un nombre público, un certificado en el que un navegador confíe y que se
renueve solo, y algo que sepa qué nodos hay. La API cuenta las solicitudes por la dirección de la que vienen
(ADR 161), así que esa dirección tiene que llegar.

## Opciones consideradas

1. Un balanceador de carga de aplicaciones, que entiende HTTP y admite el firewall web de AWS: lo que hace la entrada se
   escribiría otra vez, en sus reglas, o se haría dos veces.
2. El balanceador de carga que Kubernetes le pide a AWS por su cuenta: por fuera de Terraform, que ni lo conocería ni lo
   borraría.
3. Un balanceador de carga de red en Terraform, con el certificado, delante de la entrada propia del clúster local.

## Decisión

La opción 3.

- **TLS del navegador al balanceador de carga**, 1.3, o 1.2 con sus cifrados más fuertes, con un certificado que AWS
  emite y renueva una vez que un registro en la zona del dominio prueba de quién es el nombre.
- **TLS otra vez del balanceador de carga a la entrada**, con un certificado que el entorno firma para sí mismo: allí el
  balanceador de carga no comprueba ningún nombre, así que protege de quien escucha y no de un impostor dentro de la
  red.
- **La entrada** es el módulo del clúster local, con un pod en cada nodo; el balanceador de carga envía solo a los nodos
  cuyo pod responde, y conserva la dirección de quien llama.
- **Quién puede entrar** es una lista de direcciones, `clients`, sin valor por defecto. El puerto 443 y ningún otro.
- **Cada conexión** se guarda en el bucket de los registros.

## Consecuencias

- Sin firewall web: un balanceador de carga de red no admite ninguno. Lo que hay son los límites propios de la API
  (ADR 161).
- Después de la entrada, las solicitudes van al panel y a la API por HTTP sin cifrar dentro de la red, como en el
  clúster local.
- El panel reenvía la API propia del simulador, que no le pregunta a nadie quién es: es una herramienta para
  demostraciones. Quien puede abrir el panel puede usarla, y cualquiera que pueda abrir el panel puede registrarse
  (ADR 156). Las dos son razones para que `clients` nombre unas pocas direcciones y no las de todo el mundo.
- La zona del nombre en Route 53 tiene que existir: el dominio es de la cuenta de AWS (ADR 255).

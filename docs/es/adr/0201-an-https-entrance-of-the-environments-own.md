# 201. Una entrada por HTTPS propia del entorno

[English](../../adr/0201-an-https-entrance-of-the-environments-own.md) <!-- source: sha256 ee2d6e3a016ef1c8 -->

- Estado: aceptada; modificada por [ADR 247](0247-the-way-in-is-a-network-load-balancer.md)
- Fecha: 3 de diciembre de 2026

## Contexto

El panel y la API se comportan como lo harían en un entorno real solo por HTTPS: sus cookies son `Secure` con el
prefijo `__Host-` (ADR 158), se envía el transporte estricto, y la API toma como dirección del programa cliente solo lo
que dicen los proxies que tiene delante (ADR 161). El chart le deja la entrada al entorno (ADR 190). El entorno local
necesita una a la que un navegador de esta máquina llegue por un nombre, que termine TLS con un certificado que nadie
tenga que comprar ni registrar, y que no instale en el clúster nada que publique un tercero.

## Opciones consideradas

1. Un controlador de ingress del chart de un tercero, con sus propios recursos y sus hooks de admisión.
2. La Gateway API, con una de sus implementaciones.
3. `kubectl port-forward` hacia el panel, por HTTP plano.
4. Un servidor web propio del entorno, de la imagen que ya usa el panel, que termina TLS y reenvía al panel y a la API,
   publicado en un puerto del nodo.

## Decisión

La opción 4, el módulo `entrance` (`deploy/terraform/modules/entrance`).

- **La dirección** es `https://payments-ledger.localhost:8704`: un nombre bajo `.localhost` apunta a esta máquina sin
  tocar su archivo hosts, y el puerto escucha solo en 127.0.0.1 (ADR 195). El nodo publica en él el Service NodePort
  de la entrada (30704).
- **El servidor** es nginx, de la imagen del servidor web que fija `compose.yaml`, y corre sin root, en un sistema de
  archivos de solo lectura, bajo el nivel restringido de Pod Security del namespace. Habla TLS 1.2 y 1.3; una
  solicitud por HTTP plano en su puerto se rechaza. Las rutas de la API van al Service de la API, y todas las demás,
  al del panel, cada uno por su nombre completo; envía `X-Forwarded-Proto: https` y, como `X-Forwarded-For`, solo la
  dirección que llegó a él, así que un programa cliente no puede hacer pasar una dirección que él elija.
- **El certificado** lo firma una autoridad propia del entorno, y a los dos los hace el proveedor tls de Terraform
  (ADR 198). Nombra `payments-ledger.localhost`, `localhost` y el nombre del nodo en la red de Docker del clúster, por
  el que llegan a él las comprobaciones y las operaciones que corren allí en contenedores. El certificado de la
  autoridad se escribe en `target/cluster/authority.crt`: el navegador avisa una vez, salvo que quien lo usa elija
  confiar en ese archivo; curl confía en él con `--cacert` o `CURL_CA_BUNDLE`.
- **Los valores del producto** (`deploy/chart/values-local.yaml`) activan sus cookies `Secure`, confían en la red de
  los pods como proxies (la entrada, y el servidor del panel delante de la API), y dejan que solo la entrada llegue al
  panel y a la API desde fuera del release (ADR 202).

## Consecuencias

- El ensayo comprueba por HTTPS lo que la pila de desarrollo no puede mostrar por HTTP plano: el transporte estricto,
  las dos cookies con `__Host-`, el HTTP plano rechazado, y el inicio de sesión anotado desde la dirección de esta
  máquina mientras se ignora un `X-Forwarded-For` falsificado (el `https` de `make test-cluster`).
- El certificado sirve solo en esta máquina; un entorno real trae su propia entrada y su propio certificado.
- La dirección que ve la API es la de esta máquina tal como la ve la red del clúster: la puerta de enlace de su red de
  Docker.

# 243. PostgreSQL de RDS

[English](../../adr/0243-postgresql-from-rds.md) <!-- source: sha256 f8562af19f4b16c2 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

Las garantías del libro mayor se apoyan en PostgreSQL 18: sus bloqueos, sus restricciones y los triggers que mantienen
el pasado como era. En la nube debe ser esa misma base de datos, con alguien que la copie y le aplique los parches, y a
la que se llegue solo desde el clúster.

## Opciones consideradas

1. PostgreSQL en el clúster, con un operador de Kubernetes que lo replique y lo copie: sus discos, sus copias y sus
   cambios de versión quedarían a cargo del producto.
2. RDS para PostgreSQL: la base de datos misma, a cargo de AWS.
3. Aurora: el almacenamiento propio de AWS debajo de PostgreSQL, sobre el que no se ha probado nada aquí.

## Decisión

La opción 2, en la 18.7, la versión que corre el portátil, que RDS ofrece desde el 26 de noviembre de 2026 (su
calendario de versiones, leído el 6 de diciembre de 2026).

- **Cifrada**, su disco y sus copias con la clave del entorno, y cada conexión con TLS (`rds.force_ssl`); los servicios
  comprueban su certificado y su nombre (`sslmode=verify-full`) contra las autoridades que publica AWS.
- **Privada**: sin dirección pública, en las subredes sin salida, abierta solo a los nodos.
- **Su administrador** no es superusuario, y las migraciones no necesitan ninguno (ADR 239). Cada servicio tiene su
  propio rol, como en el portátil (ADR 176).
- **Copiada** cada noche, con lo que cambia cada cinco minutos (ADR 250). En el tamaño de producción, una segunda
  máquina en otra zona guarda los mismos datos y toma su lugar; AWS dice que eso tarda uno o dos minutos.
- **Cambia de versión cuando lo dice el código**, y nunca entra en el soporte que AWS cobra por hora.
- **Su registro** dice quién se conecta y quién se va, y los errores sin los datos de las filas ni de las sentencias
  (ADR 179).

La clase de la máquina es un valor. [La tabla de RDS](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/Concepts.DBInstanceClass.Support.html)
de qué clase corre qué versión nombra PostgreSQL 18 para `db.m9g`, la del tamaño de producción, y no para `db.t4g`, la
del tamaño pequeño; [una prueba publicada el 28 de noviembre de 2026](https://dev.classmethod.jp/en/articles/rds-postgresql-18-7-minor-versions-cve-eol/)
creó una de esas con la 18.7 de todos modos.

## Consecuencias

- Le toca al primer despliegue confirmar si `db.t4g.small` corre PostgreSQL 18: si AWS la rechaza, el tamaño pequeño
  toma otra clase, con un valor, y cuesta más.
- El disco tiene el tamaño que dicen los valores y no crece por sí solo: hacerlo crecer es un apply.
- El PostgreSQL de RDS es la compilación que hace AWS de él. Las pruebas del producto corren sobre la de la comunidad.

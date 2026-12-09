# 245. Los secretos se quedan fuera del código y del estado

[English](../../adr/0245-the-secrets-stay-out-of-the-code-and-the-state.md) <!-- source: sha256 a6d7a99a6119a522 -->

- Estado: aceptada
- Fecha: 6 de diciembre de 2026

## Contexto

El chart lee nueve secretos del clúster (ADR 192): cuatro contraseñas de la base de datos, dos de Kafka, el token de
las operaciones del worker y los dos conjuntos de claves que cifran lo que el producto vuelve a leer (ADR 173). La
entrada necesita la clave privada de su certificado. En el portátil son ejemplos que cualquiera puede leer, y el estado
de Terraform los guarda (ADR 198). En una nube no deben ser de nadie: ni estar en el código, ni en un plan, ni en el
estado, ni en las manos de nadie.

## Opciones consideradas

Cómo se crean:

1. Alguien se los inventa y los digita.
2. Terraform los genera: es fácil, y se quedan en su estado para siempre.
3. AWS los genera mientras Terraform aplica, a través de recursos que Terraform ni planea ni recuerda (recursos
   efímeros y argumentos de solo escritura, desde Terraform 1.11), y Secrets Manager los guarda.

Cómo llegan a los pods:

1. Un controlador en el clúster que los copia desde Secrets Manager: un programa más, con una identidad que los lee
   todos.
2. Un driver que los monta como archivos: el chart lee Secrets.
3. Terraform, cuando aplica, desde Secrets Manager hacia los Secrets del clúster, también a través de argumentos de
   solo escritura.

## Decisión

La opción 3 en cada caso. Diez secretos en Secrets Manager, cifrados con una clave propia del entorno: las contraseñas
y el token son 64 letras y dígitos que genera AWS; las claves de cifrado, 32 bytes hechos a partir de uno de esos; la
clave privada, la genera el proveedor de claves de Terraform. En el clúster, un Secret con los nueve que lee el chart y
otro con el certificado, los dos cifrados por EKS con la misma clave.

Cada valor tiene una revisión (`secrets.revisions`): subirla genera otro, y el siguiente apply lo escribe dondequiera
que se lea, incluida la base de datos. Las claves de cifrado son la excepción. Se generan una vez, porque una nueva
debe estar listada al lado de la anterior hasta que todo esté cifrado otra vez (ADR 173); una persona la agrega, y la
revisión lo dice.

## Consecuencias

- Quien lee el código, un plan o el estado no lee ningún secreto: las pruebas leen el plan entero buscando uno, y el
  propio Terraform se niega a guardar un valor efímero (ADR 253).
- Quien aplica podría leerlos todos, y también quien administra el clúster: son quienes operan el producto (ADR 252).
- Un secreto que cambia les llega a los pods cuando arrancan, porque lo leen como una variable: un apply cambia la
  contraseña de la base de datos, y los servicios se tienen que reiniciar justo después
  ([el despliegue](../operations/cloud-deployment.md)).
- Las claves de los datos, de los secretos y de los registros son tres, y cada una rota cada año. AWS conserva las
  versiones viejas, y lo que cifraron se abre como antes.
- Una prueba del estado mismo necesitaría una cuenta de AWS: lo que está demostrado es que el código no tiene forma
  de poner un secreto ahí.

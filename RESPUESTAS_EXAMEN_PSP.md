# Guía rápida para defensa PSP (UDP + TCP)

## 1) ¿Por qué `getUsuariosCopia()` devuelve `new HashMap<>(usuarios)`?
Porque `usuarios` es una estructura compartida por varios hilos. Si se devuelve la referencia original y otro hilo la modifica mientras se itera, puede saltar `ConcurrentModificationException`.

- Versión insegura (comentada en código): `return usuarios;`
- Versión segura (actual): `return new HashMap<>(usuarios);`

## 2) ¿Qué pasa si llega `@login#pepe` y ya existe `pepe`?
Se responde por UDP:

`ERR: usuario pepe ya existe`

No se sobreescribe el usuario existente.

## 3) ¿Qué ocurre si el cliente cierra sin `SALIR`?
En UDP no hay sesión persistente (connectionless), así que el servidor no recibe automáticamente “se cerró”.

Consecuencia práctica:
- el usuario puede quedarse en mapa como "fantasma" hasta que haya limpieza/expulsión.

En esta versión se documenta el caso y se añade comando `KICK` para expulsión administrativa.

## 4) ¿Por qué en UDP no se crea un socket por cliente y en TCP sí hay conexión por cliente?
- UDP: **connectionless**. Todos los datagramas llegan al mismo “buzón” (`DatagramSocket`) y se distingue por IP/puerto origen.
- TCP: **orientado a conexión**. Cada cliente crea una conexión punto a punto y el servidor atiende cada socket aceptado.

## Modificaciones implementadas para examen
- `!ALERTA` por UDP (broadcast inmediato, incluido emisor).
- `EXISTE fichero` por TCP (`SI N bytes` o `NO`).
- `SUBIR` con límite (`ERR TOO_BIG` si supera máximo).
- `RENOMBRAR origen destino` por TCP.
- `@whois#ip:puerto` por UDP.
- `@quien` por UDP.
- `cd` y `md` por TCP (controlando no salir de `repo`).
- `MGET` para descargar varios ficheros en una petición TCP.
- `BORRAR` por TCP.
- Broadcast con ACK (el servidor muestra `Mensaje entregado a X/Y usuarios`).
- `KICK usuario` por TCP (borra del mapa y avisa por UDP "Has sido expulsado").

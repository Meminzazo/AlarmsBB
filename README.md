<p align="center">
  <img src="docs/logo.svg" width="128" height="128" alt="Logo de AlarmsBB">
</p>

# AlarmsBB

Convierte una captura de tu horario laboral en alarmas para cada turno. Revisa la semana una sola vez y el despertador de AlarmsBB se encarga de sonar en cada fecha. También puedes crear alarmas personales independientes.

**Android 10 o posterior** · [Versiones en GitHub](https://github.com/Meminzazo/AlarmsBB/releases) · [Reportar un problema](https://github.com/Meminzazo/AlarmsBB/issues)

## Primeros pasos

1. Descarga el APK de una [publicación oficial](https://github.com/Meminzazo/AlarmsBB/releases/latest) cuando esté disponible. Comprueba que el repositorio sea `Meminzazo/AlarmsBB`.
2. Abre **Ajustes → Permisos y batería**. Activa notificaciones y alarmas exactas. Para ver los controles al encender la pantalla bloqueada, permite la pantalla completa.
3. Si tu horario incluye a varias personas, escribe tu nombre tal como aparece en la tabla en **Ajustes → Nombre en el horario** y pulsa **Guardar nombre**. Puedes cambiarlo o borrarlo en ese mismo lugar.
4. Elige la anticipación predeterminada. La opción inicial es de dos horas. El recordatorio para importar otra semana puede sonar el viernes o el sábado.
5. Antes de depender del despertador, programa una alarma personal de prueba para dentro de unos minutos. Comprueba el volumen de alarmas de Android, la pantalla bloqueada, la vibración y los controles.

En Samsung, revisa **Batería → Límites de uso en segundo plano → Aplicaciones sin autosuspensión**. Si AlarmsBB está en suspensión profunda, retírala de esa lista. Los nombres varían según la versión de One UI. [Guía de Samsung](https://www.samsung.com/mx/support/galaxy-battery/optimization/).

## Importar la semana

Comparte la imagen con AlarmsBB desde otra aplicación o pulsa **Trabajo → Importar horario**. Para una tabla compartida, usa una captura recta con los nombres, los bordes, las siete fechas de lunes a domingo y las filas de entrada y salida. También se admiten listas individuales por fecha.

El reconocimiento se ejecuta en el teléfono. Revisa los resultados, en especial las fechas calculadas, las celdas combinadas y los turnos que cruzan medianoche. Puedes elegir una anticipación para toda la semana y ajustarla por día. Pulsa **Confirmar horario** cuando las horas coincidan.

| Entrada | Anticipación | Despertar |
| --- | --- | --- |
| 15:30 | 2 h | 13:30 |
| 15:30 | 2 h 30 min | 13:00 |
| 01:00 | 2 h 30 min | 22:30 del día anterior |
| Descanso | — | Sin alarma laboral |

Una nueva importación actualiza las fechas que confirmes. Un descanso elimina la alarma laboral de esa fecha. Las fechas omitidas y las alarmas personales se conservan. Se omiten los avisos que ya pasaron. Puedes corregir un turno con el lápiz o añadirlo manualmente.

## Personalizar el despertador

- Pulsa **+** junto a **Alarmas** para crear una alarma personal. Desliza las ruedas de horas y minutos o toca el número de arriba o abajo. Selecciona días para repetirla cada semana. El calendario permite elegir una fecha concreta y quitar la repetición al confirmar.
- Cuando apagas una alarma personal de una sola vez, queda desactivada. Al volver a editarla, la fecha propuesta es el día siguiente al de edición. Se activa al guardar. Las semanales mantienen sus días.
- Pulsa **+** junto a **Trabajo** para añadir un turno. Toca la hora de la alarma para ajustar la anticipación sin cambiar la entrada. Usa el lápiz para cambiar la fecha, la entrada o la salida del turno. Al apagar la alarma laboral se eliminan esa alarma y el turno asociado. Posponer conserva ambos. Al recuperar la programación se retiran los avisos laborales y descansos vencidos.
- Desde el engranaje de **Ajustes**, abre **Ajustes generales de alarmas** para elegir el perfil común. Activa **Personalizar esta alarma** en el editor para usar otros valores.
- Toca la hora para elegir un tono del teléfono, un archivo de audio, el volumen gradual, la vibración o una imagen de fondo.
- Al sonar, arrastra el círculo en cualquier dirección para apagar o pulsa **Posponer**. Con AlarmsBB en primer plano, **Vol+** pospone y **Vol−** apaga. También puedes usar la notificación.
- Tras reiniciar el teléfono, desbloquéalo para que la aplicación pueda recuperar la programación. Si fuerzas la detención, vuelve a abrirla.

## Privacidad y permisos

El nombre del horario, los turnos y las alarmas se guardan localmente. La aplicación procesa las capturas con ML Kit y guarda los turnos confirmados. No incluye imágenes del horario en las solicitudes de actualización. Android concede acceso a las imágenes y archivos que elijas.

La app usa un servicio en primer plano para reproducir la alarma y recupera la programación tras cambios de hora, zona horaria, actualización o reinicio. El sistema y el fabricante pueden restringir la ejecución en segundo plano. Revisa las advertencias en la pantalla de alarmas.

## Actualizaciones

Al abrir la app se consulta la última publicación estable de GitHub por HTTPS. También puedes ir a **Ajustes → Buscar actualizaciones**. GitHub recibe la solicitud de red, incluida la IP de conexión. El despertador funciona sin conexión.

Cuando hay una versión nueva, revisa las notas y pulsa **Descargar**. AlarmsBB controla el origen, el tamaño, el SHA-256 si GitHub lo proporciona, el identificador de aplicación, la versión y la firma. Si Android lo solicita, permite instalar desde AlarmsBB, vuelve y pulsa **Instalar**. Android pide la confirmación final. Puedes retirar este permiso después.

Si aparece un error de firma, comprueba el origen y la clave de la instalación actual. Desinstalar puede borrar tus alarmas y ajustes. Una compilación de depuración suele utilizar otra firma.

## Desarrollo

Proyecto de un módulo Android con Kotlin, Jetpack Compose, Material 3, Hilt, Room, DataStore, WorkManager y ML Kit. El módulo `app` usa SDK mínimo 29 y SDK de compilación 37. Abre el proyecto en Android Studio con el SDK correspondiente y usa el wrapper de Gradle incluido.

Pruebas locales y análisis estático en Windows, sin generar APK:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

En macOS o Linux:

```sh
sh gradlew :app:testDebugUnitTest :app:lintDebug
```

Para validar una versión, prueba en un dispositivo el reconocimiento de una tabla ficticia, el timbrado con pantalla apagada, la recuperación tras reiniciar y la actualización desde una versión anterior firmada.

## Publicar una versión

1. Incrementa `versionCode` y `versionName` en [app/build.gradle.kts](app/build.gradle.kts). Por ejemplo, para pasar de 1.0 a 1.1 usa un código superior al anterior.
2. Genera un APK de lanzamiento firmado con la misma clave que la versión distribuida. Conserva el almacén de claves y sus contraseñas fuera del repositorio.
3. Crea una publicación estable en GitHub Releases con una etiqueta como `v1.1` o `v1.1.0`, notas de cambios y un único APK universal de hasta 180 MiB. Usa un nombre sencillo como `AlarmsBB-v1.1.apk`.
4. Marca la publicación como la más reciente. El actualizador necesita una publicación pública y accesible sin credenciales. Si cambias de repositorio, actualiza también [Release.kt](app/src/main/java/com/meminzazo/alarmsbb/domain/model/Release.kt) y los enlaces de esta guía.

Antes de compartir un repositorio, revisa los archivos y el historial completo. Usa datos ficticios en pruebas e incidencias. Evita publicar horarios reales, información de compañeros, claves privadas, contraseñas o rutas locales.

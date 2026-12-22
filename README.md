# Pro Gallery

Galería Android 100% local (sin nube, sin internet). Kotlin + Jetpack Compose.

## Cómo obtener el APK
1. Sube TODO el contenido de esta carpeta a tu repositorio (incluida la carpeta `.github`).
2. En GitHub entra a **Actions → Build APK** (se ejecuta solo al subir; también con "Run workflow").
3. Cuando termine (unos 5-8 min), descarga `ProGallery.apk` desde **Releases** (a la derecha en la página del repo) o desde el artefacto `ProGallery-APK` del workflow.
4. Instálalo en el teléfono (Android 9 o superior) y concede los permisos.

## Funciones
- Secciones: Todo, Fotos, Videos, Álbumes, Bóveda · buscador arriba a la derecha
- 8 temas oscuros (negro + rojo por defecto), ordenar por fecha/nombre/tamaño, pellizcar para cambiar el tamaño de las miniaturas
- Álbumes fijables (mantén pulsado) · selección múltiple: compartir, ocultar, mover, copiar, eliminar
- Bóveda: mueve (no copia) a `.ProGalleryVault` con `.nomedia`; sobrevive a desinstalar; PIN opcional; "Mostrar" devuelve a la carpeta original
- Visor: zoom (pellizco / doble toque), editor completo (13 filtros con intensidad, 12 ajustes finos, recorte libre con esquinas arrastrables y proporciones, enderezar, texto movible, dibujo a mano, deshacer/rehacer, mantener pulsado para comparar con el original; guarda copia),
  compartir, eliminar, editar, ocultar, fondo de pantalla, tamaño, abrir con, mover, copiar, guardar, establecer como, renombrar
- Papelera: lo que eliminas se guarda 30 días y se puede restaurar (Ajustes → Papelera)
- Scroll rápido arrastrable en la cuadrícula; encabezados por día
- Panel lateral derecho para ordenar rápido a una carpeta
- Modo deslizar: derecha = mover a la carpeta elegida, izquierda = marcar para eliminar (se confirma al final, con deshacer)
- Video: brillo (deslizar a la izquierda), volumen (derecha), mini pantalla (PiP), reproducción con pantalla apagada

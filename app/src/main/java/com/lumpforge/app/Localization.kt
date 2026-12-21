package com.lumpforge.app

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

object AppLanguage {
    private const val PREFS = "lumpforge_settings"
    private const val KEY_LANGUAGE = "app_language"
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val SPANISH = "es"

    fun selected(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, SYSTEM) ?: SYSTEM

    fun set(context: Context, language: String) {
        require(language in setOf(SYSTEM, ENGLISH, SPANISH))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, language).apply()
    }

    fun wrap(base: Context): Context {
        val language = selected(base)
        if (language == SYSTEM) return base
        val locale = Locale.forLanguageTag(language)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    fun label(context: Context): String = when (selected(context)) {
        SPANISH -> context.getString(R.string.language_spanish)
        ENGLISH -> context.getString(R.string.language_english)
        else -> context.getString(R.string.language_system)
    }
}

object LumpForgeText {
    private val resources = mapOf(
        "Ajustes" to R.string.settings,
        "Elegir carpeta" to R.string.choose_folder,
        "Volver" to R.string.back,
        "↑  Arriba" to R.string.go_up,
        "Cambiar" to R.string.change,
        "Error" to R.string.error,
        "No se pudo cargar el directorio WAD." to R.string.wad_directory_load_error,
        "Esta carpeta está vacía." to R.string.folder_empty,
        "Archivo seleccionado" to R.string.selected_file,
        "Toca el archivo para explorar sus recursos internos." to R.string.tap_file_to_explore,
        "Ajustes de audio" to R.string.audio_settings,
        "Reproductor MIDI predeterminado: Android integrado." to R.string.default_midi_player,
        "Los motores externos se instalan como aplicaciones auxiliares. LumpForge no descarga ni ejecuta bibliotecas desde el almacenamiento." to R.string.external_engine_info,
        "Motor MIDI seleccionado" to R.string.selected_engine,
        "Android integrado" to R.string.android_builtin,
        "Reproductor predeterminado; no necesita SoundFont." to R.string.default_player_no_sf,
        "En uso" to R.string.in_use,
        "Usar" to R.string.use,
        "Motores externos compatibles" to R.string.external_engines,
        "No hay motores externos compatibles instalados. Cuando estén disponibles, podrás instalarlos desde un APK descargado manualmente." to R.string.no_external_engines,
        "requiere .sf2" to R.string.requires_sf2,
        "no requiere .sf2" to R.string.no_sf2,
        "habilitado" to R.string.enabled,
        "deshabilitado" to R.string.disabled,
        "exportado" to R.string.exported,
        "no exportado" to R.string.not_exported,
        "ninguno" to R.string.none,
        "Seleccionado" to R.string.selected,
        "Actualizar lista de complementos" to R.string.refresh_addons,
        "Instala el APK y actualiza esta lista. LumpForge iniciará automáticamente el servicio del complemento al reproducir un MIDI." to R.string.install_addon,
        "Ninguno seleccionado" to R.string.none_selected,
        "Seleccionar SoundFont (.sf2)" to R.string.select_soundfont,
        "Cambiar SoundFont" to R.string.change_soundfont,
        "Los motores que requieren SoundFont utilizan el archivo .sf2 seleccionado. Otros motores pueden reproducir sin ese archivo." to R.string.soundfont_info,
        "Cerrar" to R.string.close,
        "Nombre" to R.string.name,
        "Tamaño" to R.string.size,
        "(sin nombre)" to R.string.unnamed,
        "Recurso seleccionado" to R.string.selected_resource,
        "Detener sonido" to R.string.stop_sound,
        "Reproducir sonido" to R.string.play_sound,
        "Recurso de audio compatible. Pulsa «Reproducir audio» para escucharlo." to R.string.audio_preview_info,
        "Reproducir audio" to R.string.play_archive_audio,
        "Pausar audio" to R.string.pause_archive_audio,
        "Reanudar audio" to R.string.resume_archive_audio,
        "Detener audio" to R.string.stop_archive_audio,
        "Cargando audio…" to R.string.loading_archive_audio,
        "Reproduciendo audio." to R.string.archive_audio_playing,
        "Audio en pausa." to R.string.archive_audio_paused,
        "Audio finalizado." to R.string.archive_audio_finished,
        "No se pudo reproducir este audio." to R.string.archive_audio_error,
        "El audio está vacío o supera el límite de 64 MB." to R.string.archive_audio_limit,
        "El audio supera el límite de 64 MB para reproducción." to R.string.archive_audio_limit,
        "El audio cambió o no se pudo copiar completo desde el archivo." to R.string.archive_audio_copy_error,
        "Pausar música" to R.string.pause_music,
        "Reanudar música" to R.string.resume_music,
        "Pausando música…" to R.string.pause_progress,
        "Reanudando música…" to R.string.resume_progress,
        "Reproducir música" to R.string.play_music,
        "Detener música" to R.string.stop_music,
        "Exportar pista MIDI" to R.string.export_midi,
        "La reproducción predeterminada utiliza el banco de instrumentos del sistema Android. Los complementos externos y sus SoundFonts se configuran desde Ajustes." to R.string.midi_playback_info,
        "Líneas del mapa y posiciones de objetos. La vista texturizada y las alturas se incorporarán en otra etapa." to R.string.map_info,
        "Texturas disponibles" to R.string.textures_available,
        "El mapa no contiene vértices conectados a líneas." to R.string.map_no_vertices,
        "Restablecer" to R.string.reset,
        "━ Geometría" to R.string.geometry,
        "● Objetos" to R.string.objects,
        "Toca elementos · Pellizca para zoom · Arrastra para mover" to R.string.map_gesture,
        "Sin flags de línea activados." to R.string.no_line_flags,
        "Sectores adyacentes" to R.string.adjacent_sectors,
        "Inspeccionar sector" to R.string.inspect_sector,
        "No se pudieron resolver los sectores adyacentes." to R.string.adjacent_error,
        "Editar sector" to R.string.edit_sector,
        "Los cambios se guardarán en una copia nueva del WAD. El archivo original no se modificará." to R.string.save_copy_warning,
        "Altura del suelo" to R.string.floor_height,
        "Altura del techo" to R.string.ceiling_height,
        "máximo 8 caracteres" to R.string.max_chars,
        "Iluminación" to R.string.lighting,
        "Especial" to R.string.special,
        "Tag" to R.string.tag,
        "Creando y verificando la copia…" to R.string.creating_copy,
        "Cancelar" to R.string.cancel,
        "Guardar copia" to R.string.save_copy,
        "Propiedades del sector" to R.string.sector_properties,
        "Editar" to R.string.edit,
        "Explora tus archivos" to R.string.explore_files,
        "Elige una carpeta para comenzar a explorar WAD, PK3, ZIP y otros recursos de juegos." to R.string.choose_folder_intro,
        "Seleccionar carpeta" to R.string.select_folder,
        "LumpForge solo accederá a la carpeta que autorices." to R.string.folder_permission,
        "Abrir" to R.string.open,
        "Elegir textura" to R.string.texture_choose,
        "Cambiar textura" to R.string.texture_change,
        "No hay texturas para explorar" to R.string.no_textures,
        "Ocultar objetos" to R.string.hide_objects,
        "Mostrar objetos" to R.string.show_objects,
        "Propiedades del objeto" to R.string.object_properties,
        "Propiedades de la línea" to R.string.line_properties,
        "Ninguno" to R.string.no_side,
        "Idioma de la aplicación" to R.string.language_title,
        "Idioma" to R.string.language_dialog,
        "Seguir idioma del teléfono" to R.string.language_system,
        "Español" to R.string.language_spanish,
        "English" to R.string.language_english,
        "Cambiar idioma" to R.string.language_change,
        "Selecciona un recurso para intentar previsualizarlo." to R.string.select_resource,
        "Reproducción musical finalizada." to R.string.music_finished,
        "Reproducción detenida." to R.string.playback_stopped,
        "Cargando efecto de sonido…" to R.string.loading_sound,
        "El sonido está vacío o supera el límite de lectura." to R.string.sound_empty,
        "Reproducción finalizada." to R.string.playback_finished,
        "No se pudo reproducir este sonido." to R.string.sound_error,
        "Selecciona un archivo SoundFont con extensión .sf2." to R.string.select_sf2,
        "No se pudo seleccionar el SoundFont." to R.string.sf_select_error,
        "Preparando música…" to R.string.preparing_music,
        "Música en pausa." to R.string.music_paused,
        "No se pudo pausar la música." to R.string.pause_error,
        "Reanudando música con el reproductor MIDI de Android." to R.string.resume_android,
        "No se pudo reanudar la música." to R.string.resume_error,
        "La pista musical todavía no está preparada." to R.string.track_not_ready,
        "El motor seleccionado ya no está instalado. Se usará Android MIDI." to R.string.engine_missing,
        "Preparando el reproductor MIDI de Android…" to R.string.prepare_android,
        "Reproduciendo MIDI con Android." to R.string.playing_android,
        "Android no pudo reproducir esta pista MIDI." to R.string.android_play_error,
        "Archivo MIDI exportado correctamente." to R.string.midi_exported,
        "No se pudo guardar el MIDI." to R.string.midi_save_error,
        "El directorio WAD todavía no está cargado." to R.string.wad_not_loaded,
        "No hay un mapa clásico seleccionado." to R.string.no_classic_map,
        "Selecciona primero un marcador de mapa." to R.string.select_map_marker,
        "El mapa seleccionado cambió. Vuelve a seleccionarlo antes de guardar." to R.string.map_changed,
        "El mapa no contiene el recurso SECTORS." to R.string.sectors_missing,
        "El recurso SECTORS no usa registros Doom clásicos de 26 bytes." to R.string.sectors_invalid,
        "El sector seleccionado no existe en el recurso SECTORS." to R.string.sector_not_found,
        "No se encontró la carpeta para guardar la copia." to R.string.output_folder_missing,
        "No se pudo verificar la copia guardada." to R.string.copy_verify_failed,
        "La verificación no encontró los valores nuevos en el sector guardado." to R.string.sector_values_verify_failed,
        "No se pudo guardar la copia editada." to R.string.save_copy_error,
        "No se pudo leer el contenido." to R.string.read_content_error,
        "Android no pudo abrir este archivo." to R.string.open_file_error,
        "No se pudo interpretar el WAD." to R.string.parse_wad_error,
        "Leyendo definiciones de TEXTURES…" to R.string.read_textures,
        "Leyendo PNAMES y definiciones de texturas…" to R.string.read_pnames,
        "TEXTURES está vacío o supera el límite de lectura." to R.string.textures_empty,
        "No se encontró PNAMES en el WAD abierto ni en los IWAD cargados." to R.string.pnames_missing,
        "PNAMES está vacío o supera el límite de lectura." to R.string.pnames_empty,
        "No se encontraron definiciones de texturas." to R.string.texture_defs_missing,
        "No se pudieron leer las definiciones de texturas." to R.string.texture_defs_error,
        "Efecto de sonido Doom DMX. Pulsa «Reproducir sonido» para escucharlo." to R.string.dmx_preview,
        "Música" to R.string.music,
        "La pista musical está vacía o supera el límite de lectura." to R.string.music_empty,
        "La pista ya está en formato Standard MIDI." to R.string.midi_standard,
        "El recurso no contiene una pista MUS ni Standard MIDI reconocible." to R.string.music_format_error,
        "No se pudo interpretar la pista musical." to R.string.music_parse_error,
        "Leyendo geometría del mapa…" to R.string.reading_map,
        "No se pudo interpretar la geometría de este mapa." to R.string.map_parse_error,
        "Este recurso contiene datos de script y no es una imagen." to R.string.script_not_image,
        "El recurso está vacío o supera el límite de vista previa." to R.string.preview_too_large,
        "El recurso existe, pero no se reconoce como PNG, imagen compatible ni Doom Patch." to R.string.preview_unknown,
        "Vista previa de imagen Doom." to R.string.doom_preview,
        "No se pudo generar la vista previa." to R.string.preview_error,
        "No hay un sector seleccionado." to R.string.no_sector_selected,
        "La altura del suelo debe ser un número entero." to R.string.floor_integer,
        "La altura del techo debe ser un número entero." to R.string.ceiling_integer,
        "La iluminación debe ser un número entero." to R.string.lighting_integer,
        "El especial debe ser un número entero." to R.string.special_integer,
        "El tag debe ser un número entero." to R.string.tag_integer,
        "Revisa los valores introducidos." to R.string.check_values,
        "El WAD original permanece intacto." to R.string.wad_original_intact,
        "Gráfico / sprite" to R.string.category_graphic,
        "Textura de piso" to R.string.category_floor,
        "Parche gráfico" to R.string.category_patch,
        "Textura PNG" to R.string.category_png,
        "Mapa" to R.string.category_map,
        "Datos de mapa" to R.string.category_map_data,
        "Script" to R.string.category_script,
        "Sonido" to R.string.category_sound,
        "Marcador" to R.string.category_marker,
        "Definición de textura" to R.string.category_texture,
        "Recurso" to R.string.category_resource,
        "Enemigo" to R.string.thing_enemy,
        "Objeto / recogible" to R.string.thing_pickup,
        "Arma" to R.string.thing_weapon,
        "Decoración / otro" to R.string.thing_decoration,
        "Todas las dificultades" to R.string.flag_all,
        "Fácil (niveles 1–2)" to R.string.flag_easy,
        "Media (nivel 3)" to R.string.flag_medium,
        "Difícil (niveles 4–5)" to R.string.flag_hard,
        "Emboscada (no despierta por sonido)" to R.string.flag_ambush,
        "Solo multijugador" to R.string.flag_multiplayer,
        "No aparece en combate a muerte (Boom)" to R.string.flag_deathmatch,
        "No aparece en cooperativo (Boom)" to R.string.flag_coop,
        "Amistoso (MBF)" to R.string.flag_friendly,
        "Impasable: bloquea jugadores, monstruos y proyectiles" to R.string.flag_blocking,
        "Bloquea monstruos" to R.string.flag_monsters,
        "Dos lados" to R.string.flag_two_sided,
        "Textura superior no anclada" to R.string.flag_upper,
        "Textura inferior no anclada" to R.string.flag_lower,
        "Secreto en el automapa" to R.string.flag_secret,
        "Bloquea el sonido" to R.string.flag_sound,
        "No mostrar en el automapa" to R.string.flag_hide_map,
        "Siempre mostrar en el automapa" to R.string.flag_show_map,
        "Normal" to R.string.sector_normal,
        "Luz que parpadea aleatoriamente" to R.string.sector_flicker,
        "Luz estroboscópica rápida (0,5 s)" to R.string.sector_strobe_fast,
        "Luz estroboscópica lenta (1 s)" to R.string.sector_strobe_slow,
        "Daño del 20 % y luz intermitente" to R.string.sector_damage_flicker,
        "Suelo dañino (10 %)" to R.string.sector_damage_10,
        "Suelo dañino (5 %)" to R.string.sector_damage_5,
        "Puerta: se cierra a los 30 s" to R.string.sector_door_30,
        "Salida al morir con el efecto activo" to R.string.sector_exit,
        "Luz estroboscópica rápida sincronizada" to R.string.sector_strobe_sync_fast,
        "Luz estroboscópica lenta sincronizada" to R.string.sector_strobe_sync_slow,
        "Puerta: se abre a los 300 s" to R.string.sector_door_300,
        "Suelo dañino (20 %)" to R.string.sector_damage_20,
        "Luz con parpadeo aleatorio" to R.string.sector_flicker2,
        "Bits no interpretados: " to R.string.unknown_bits,
        "Textura del suelo (máximo 8 caracteres)" to R.string.floor_texture_input,
        "Textura del techo (máximo 8 caracteres)" to R.string.ceiling_texture_input,
        "Iluminación (0–255)" to R.string.lighting_input,
        "Especial (0–65535)" to R.string.special_input,
        "Tag (0–65535)" to R.string.tag_input,
        "Reproducción musical detenida." to R.string.music_stopped,
        "Este recurso contiene datos de definición, no una imagen individual." to R.string.definition_not_image,
        "Pista lista para exportar. Selecciona un SoundFont .sf2 para reproducirla aquí." to R.string.midi_ready_export,
        " necesita un SoundFont .sf2. Selecciónalo en Ajustes de audio." to R.string.soundfont_needed,
        "Solicitando pausa a FluidSynth…" to R.string.request_pause,
        "Solicitando reanudación a FluidSynth…" to R.string.request_resume,
        "Todos los parches se encontraron y se decodificaron." to R.string.patches_found,
        "No se pudo reconstruir la textura." to R.string.texture_no_preview,
        "Luz oscilante" to R.string.sector_oscillating_light,
        "Secreto" to R.string.sector_secret,
        "Inicio" to R.string.home,
        "Tema" to R.string.theme,
        "Sistema" to R.string.system,
        "Oscuro" to R.string.dark,
        "Claro" to R.string.light,
        "Acceso a todos los archivos" to R.string.all_files_access_title,
        "Permiso necesario" to R.string.permission_required,
        "Conceder acceso" to R.string.grant_all_files_access,
        "Administrar" to R.string.manage_access,
        "Permiso concedido" to R.string.access_granted,
        "LumpForge necesita acceso a todos los archivos para explorar y editar WAD, PK3, ZIP y sus recursos desde cualquier almacenamiento. Android mostrará una pantalla del sistema donde debes activar «Permitir administrar todos los archivos»." to R.string.all_files_access_onboarding,
        "Preparando gráfico…" to R.string.archive_graphic_loading,
        "El archivo ya no está disponible." to R.string.archive_file_unavailable,
        "El recurso no es un PNG válido ni un Doom Patch compatible." to R.string.doom_patch_invalid,
        "Salir de LumpForge" to R.string.exit_app,
        "¿Quieres cerrar la aplicación?" to R.string.exit_confirmation,
        "El Doom Patch necesita una paleta PLAYPAL del WAD o IWAD para editarse." to R.string.doom_patch_palette_required,
        "Salir" to R.string.exit,
        "El recurso no es un PNG válido ni un Doom Patch compatible." to R.string.doom_patch_invalid,
        "Editar imagen / Doom Patch" to R.string.edit_image_doom_patch,
        "Guardar Doom Patch" to R.string.save_doom_patch,
        "Guardando imagen…" to R.string.saving_image,
        "Almacenamientos" to R.string.storage_locations,
        "Subir nivel" to R.string.parent_folder,
        "No hay archivos WAD, PK3 o ZIP en esta carpeta." to R.string.no_archives_found,
        "Ajustes de archivos" to R.string.archive_settings,
        "Ajustes de audio" to R.string.audio_settings_button,
        "Almacenamientos disponibles" to R.string.storage_available,
        "Almacenamientos" to R.string.storage,
        "No hay almacenamientos disponibles." to R.string.no_storage,
        "No hay archivos WAD, PK3 o ZIP en esta carpeta." to R.string.no_archives,
        "Contenido" to R.string.contents,
        "Ruta no segura" to R.string.unsafe_path,
        "Duplicado" to R.string.duplicate,
        "Carpeta" to R.string.folder,
        "Exportar" to R.string.export,
        "Reemplazar" to R.string.replace,
        "files" to R.string.files_label,
        "duplicate groups" to R.string.duplicate_groups,
        "expanded" to R.string.expanded,
        "repeated entries are preserved as separate resources." to R.string.repeated_entries,
        "Archivos: " to R.string.archive_files_prefix,
        "Grupos duplicados: " to R.string.archive_duplicate_groups_prefix,
        "descomprimido" to R.string.archive_expanded,
        "Las entradas repetidas se conservan como recursos separados." to R.string.archive_repeated_entries,
        "Entradas duplicadas" to R.string.duplicate_entries,
        "Esta entrada tiene duplicados. Puedes conservar todas las ocurrencias o eliminar las demás con la misma ruta. La ocurrencia seleccionada será la que se edite." to R.string.duplicate_choice,
        "Eliminar duplicados" to R.string.remove_duplicates,
        "Mantener duplicados" to R.string.keep_duplicates,
        "Guardar archivo" to R.string.save_file,
        "Se conservarán las entradas duplicadas." to R.string.duplicates_keep_note,
        "Se eliminarán las otras entradas duplicadas de la misma ruta." to R.string.duplicates_remove_note,
        "Sobrescribir el original crea primero una copia de respaldo .bk que no se reemplaza si ya existe." to R.string.overwrite_backup_note,
        "Confirmar sobrescritura" to R.string.overwrite_confirm,
        "Se reconstruirá el archivo original y se guardará primero un respaldo .bk con un nombre libre. Esta acción no se puede deshacer desde LumpForge." to R.string.overwrite_warning,
        "Entrada exportada." to R.string.entry_exported,
        "Copia de archivo guardada." to R.string.archive_copy_saved,
        "Archivo sobrescrito." to R.string.archive_overwritten,
        "Archivo sobrescrito. Respaldo: " to R.string.archive_overwritten_backup_prefix,
        "Vista previa" to R.string.archive_preview,
        "Selecciona una imagen o un archivo de texto compatible." to R.string.archive_preview_select,
        "Vista previa no disponible para este tipo de archivo todavía." to R.string.archive_preview_unavailable,
        "El recurso está vacío." to R.string.archive_preview_empty,
        "Selecciona un archivo, no una carpeta." to R.string.archive_preview_select_file,
        "No se pueden previsualizar rutas inseguras." to R.string.archive_preview_unsafe,
        "La imagen supera el límite de 64 MB para vista previa." to R.string.archive_preview_image_limit,
        "Android no pudo decodificar este formato de imagen." to R.string.archive_preview_decode,
        "Android no pudo decodificar esta imagen." to R.string.archive_preview_decode,
        "No hay memoria suficiente para previsualizar esta imagen." to R.string.archive_preview_memory,
        "Este archivo no parece contener texto legible." to R.string.archive_preview_text_error,
        "No se pudo generar la vista previa del recurso." to R.string.archive_preview_error,
        "La vista previa muestra solamente los primeros 512 KB." to R.string.archive_preview_truncated,
        "Editar texto" to R.string.archive_text_edit,
        "Editar imagen" to R.string.archive_image_edit,
        "Mostrar cuadrícula" to R.string.archive_image_show_grid,
        "Ocultar cuadrícula" to R.string.archive_image_hide_grid,
        "Restablecer vista" to R.string.archive_image_reset_view,
        "Pincel" to R.string.archive_image_brush,
        "Línea" to R.string.archive_image_line,
        "Rectángulo" to R.string.archive_image_rectangle,
        "Elipse" to R.string.archive_image_ellipse,
        "Cuentagotas" to R.string.archive_image_eyedropper,
        "Selección rectangular" to R.string.archive_image_select_rectangle,
        "Selección libre" to R.string.archive_image_select_free,
        "Selección rectangular activa: arrastra sobre el área." to R.string.archive_image_select_rectangle_active,
        "Selección libre activa: rodea el área con el dedo." to R.string.archive_image_select_free_active,
        "Mover selección" to R.string.archive_image_move_selection,
        "Mover selección activo: arrastra para desplazar los píxeles." to R.string.archive_image_move_selection_active,
        "Pegar activo: toca la posición de destino." to R.string.archive_image_paste_active,
        "Copiar" to R.string.archive_image_copy,
        "Cortar" to R.string.archive_image_cut,
        "Eliminar" to R.string.archive_image_delete,
        "Pegar" to R.string.archive_image_paste,
        "Voltear H" to R.string.archive_image_flip_horizontal,
        "Voltear V" to R.string.archive_image_flip_vertical,
        "Rotar ↻" to R.string.archive_image_rotate_clockwise,
        "Rotar ↺" to R.string.archive_image_rotate_counterclockwise,
        "La transformación no cabe dentro de los límites de la imagen." to R.string.archive_image_transform_bounds_error,
        "No hay contenido seleccionado para transformar." to R.string.archive_image_transform_missing,
        "Deseleccionar" to R.string.archive_image_deselect,
        "No se pudo copiar la selección." to R.string.archive_image_copy_failed,
        "No se pudo aplicar la operación de selección." to R.string.archive_image_selection_apply_error,
        "Primero crea una selección." to R.string.archive_image_selection_required,
        "La selección está vacía." to R.string.archive_image_selection_empty,
        "Las dimensiones de la imagen no son válidas." to R.string.archive_image_invalid_dimensions,
        "La selección libre necesita al menos tres puntos." to R.string.archive_image_free_selection_points,
        "La selección supera el límite de 8 megapíxeles para proteger la memoria." to R.string.archive_image_selection_limit,
        "La selección no contiene píxeles." to R.string.archive_image_selection_no_pixels,
        "El contenido del portapapeles no es válido." to R.string.archive_image_clipboard_invalid,
        "No hay una selección activa." to R.string.archive_image_selection_missing,
        "No hay contenido seleccionado para mover." to R.string.archive_image_selection_move_missing,
        "El portapapeles está vacío." to R.string.archive_image_clipboard_empty,
        "Bote de pintura" to R.string.archive_image_fill,
        "Bote de pintura activo" to R.string.archive_image_fill_active,
        "Tolerancia del relleno" to R.string.archive_image_fill_tolerance,
        "Aplicando cambio…" to R.string.archive_image_applying,
        "No se pudo aplicar la herramienta." to R.string.archive_image_apply_error,
        "No se pudo reconstruir el historial de edición." to R.string.archive_image_history_error,
        "El área es demasiado compleja para rellenarla de forma segura." to R.string.archive_image_fill_complex,
        "El bote de pintura está limitado a imágenes de 8 megapíxeles para proteger la memoria." to R.string.archive_image_fill_pixel_limit,
        "No hay memoria suficiente para preparar la vista previa." to R.string.archive_image_preview_memory,
        "No hay memoria suficiente para aplicar el cambio." to R.string.archive_image_apply_memory,
        "Línea activa" to R.string.archive_image_line_active,
        "Rectángulo activo" to R.string.archive_image_rectangle_active,
        "Elipse activa" to R.string.archive_image_ellipse_active,
        "Cuentagotas activo: toca un píxel del PNG original." to R.string.archive_image_eyedropper_active,
        "Cuentagotas activo: toca un píxel de la imagen visible." to R.string.archive_image_eyedropper_active,
        "Guardando PNG…" to R.string.archive_image_saving,
        "Borrador" to R.string.archive_image_eraser,
        "Pincel activo" to R.string.archive_image_brush_active,
        "Borrador activo" to R.string.archive_image_eraser_active,
        "Tamaño del pincel" to R.string.archive_image_brush_size,
        "Deshacer" to R.string.archive_image_undo,
        "Rehacer" to R.string.archive_image_redo,
        "Guardar PNG" to R.string.archive_image_save,
        "La transparencia y las dimensiones originales se conservan." to R.string.archive_image_preserve,
        "Preparando imagen PNG…" to R.string.archive_image_loading,
        "El PNG supera el límite de 64 MB para edición." to R.string.archive_image_limit,
        "La edición directa de imágenes está disponible para archivos PNG." to R.string.archive_image_png_only,
        "La edición directa de imágenes está disponible para archivos PNG seguros." to R.string.archive_image_png_safe,
        "El recurso tiene extensión PNG, pero su contenido no es un PNG válido." to R.string.archive_image_invalid_png,
        "Android no pudo leer las dimensiones del PNG." to R.string.archive_image_dimensions,
        "La imagen supera el límite de edición de 4096 px por lado y 16 megapíxeles." to R.string.archive_image_dimensions_limit,
        "Android no pudo decodificar el PNG original." to R.string.archive_image_decode,
        "No hay memoria suficiente para preparar la imagen." to R.string.archive_image_memory,
        "Android no pudo codificar la imagen editada como PNG." to R.string.archive_image_encode,
        "No se pudo guardar el PNG editado." to R.string.archive_image_save_error,
        "Guardar cambios" to R.string.archive_text_save,
        "Codificación conservada: " to R.string.archive_text_encoding,
        "Contenido del recurso" to R.string.archive_text_content,
        "caracteres" to R.string.archive_text_characters,
        "Solo se pueden editar textos completos de hasta 256 KB." to R.string.archive_text_limit,
        "Exportar lump" to R.string.export_lump,
        "Reemplazar lump" to R.string.replace_lump,
        "Al sobrescribir un WAD, LumpForge conserva los demás lumps, su orden y los duplicados que decidas mantener." to R.string.archive_wad_overwrite_note,
        "Buscar recursos" to R.string.archive_search,
        "Limpiar" to R.string.archive_clear,
        "Buscar en todo el archivo" to R.string.archive_search_all,
        "Buscar en esta carpeta" to R.string.archive_search_folder,
        "Seleccionar" to R.string.archive_select_mode,
        "Terminar selección" to R.string.archive_finish_selection,
        "Nombre ↓" to R.string.archive_sort_name_desc,
        "Tamaño ↓" to R.string.archive_sort_size_desc,
        "Orden original" to R.string.archive_sort_original,
        "Nombre ↑" to R.string.archive_sort_name_asc,
        "Nombre A–Z" to R.string.archive_sort_name_az,
        "Nombre Z–A" to R.string.archive_sort_name_za,
        "Mayor tamaño" to R.string.archive_sort_largest,
        "Todo" to R.string.archive_filter_all,
        "Carpetas" to R.string.archive_filter_folders,
        "Imágenes" to R.string.archive_filter_images,
        "Texto" to R.string.archive_filter_text,
        "Audio" to R.string.archive_filter_audio,
        "Otros" to R.string.archive_filter_other,
        "Rutas inseguras" to R.string.archive_filter_unsafe,
        "seleccionados" to R.string.archive_selected_count,
        "Seleccionar visibles" to R.string.archive_select_visible,
        "Exportar ZIP" to R.string.archive_export_zip,
        "Todo el archivo" to R.string.archive_whole_archive,
        "No hay resultados para esta búsqueda." to R.string.archive_no_search_results,
        "No hay recursos que coincidan con el filtro." to R.string.archive_no_filter_results,
        "Contraer" to R.string.archive_collapse_preview,
        "Expandir" to R.string.archive_expand_preview,
        "Exportación múltiple completada." to R.string.archive_batch_exported,
        "Selecciona al menos un recurso para exportar." to R.string.archive_batch_select_first,
        "Puedes exportar un máximo de 500 recursos a la vez." to R.string.archive_batch_limit_count,
        "No se pueden exportar carpetas ni rutas inseguras." to R.string.archive_batch_unsafe,
        "Cada recurso debe tener un tamaño máximo de 64 MB." to R.string.archive_batch_limit_entry,
        "La selección supera el límite combinado de 256 MB." to R.string.archive_batch_limit_total,
        "No se pudieron exportar los recursos seleccionados." to R.string.archive_batch_error,
        "No se pudo preparar la exportación múltiple." to R.string.archive_batch_prepare_error,
        "Modificado" to R.string.archive_edit_modified,
        "Cambios pendientes: " to R.string.archive_pending_count_prefix,
        "Ver cambios pendientes" to R.string.archive_view_pending,
        "Descartar todos los cambios" to R.string.archive_discard_all,
        "Cambios pendientes" to R.string.archive_pending_title,
        "Descartar todos" to R.string.archive_discard_all_short,
        "Descartar" to R.string.archive_discard,
        "Recurso #" to R.string.archive_resource_number,
        "La pestaña activa no tiene cambios pendientes." to R.string.archive_active_no_pending,
        "Esta pestaña tiene cambios pendientes. Guárdalos o descártalos desde el menú lateral antes de cerrarla." to R.string.archive_close_pending_warning,
        "Se aplicarán " to R.string.archive_save_applies_prefix,
        " modificaciones en una sola reconstrucción del archivo." to R.string.archive_save_applies_suffix,
        "Sobrescribir el original crea un único respaldo .bk antes de reemplazarlo." to R.string.archive_single_backup_note,
        "Copia editada guardada y abierta en una pestaña nueva." to R.string.archive_copy_opened,
        "Se descartaron todos los cambios pendientes." to R.string.archive_discarded_all,
    )

    fun resolve(context: Context, source: String): String {
        resources[source]?.let { return context.getString(it) }
        return resolveDynamic(context, source)
    }

    private fun resolveDynamic(context: Context, source: String): String {
        if (source.startsWith("El texto contiene caracteres que no admite la codificación original (")) {
            val encoding = source.substringAfterLast("(").substringBefore(")")
            return "The edited text contains characters that cannot be represented using " + encoding + "."
        }
        Regex("^(\\d+) elementos$").matchEntire(source)?.let { return "${it.groupValues[1]} items" }
        fun starts(prefix: String, english: String): String? =
            if (source.startsWith(prefix)) english + source.removePrefix(prefix) else null
        starts("Vista previa de imagen · ", "Image preview · ")?.let { return it }
        starts("Índice: ", "Index: ")?.let { return it }
        starts("Offset: ", "Offset: ")?.let { return it }
        starts("Tamaño: ", "Size: ")?.let { return it }
        starts("DoomEd: #", "DoomEd: #")?.let {
            val category = source.substringAfter(" · ", "")
            return if (category.isNotEmpty()) source.substringBefore(" · ") + " · " + resolve(context, category) else it
        }
        starts("Posición X: ", "X position: ")?.let { return it }
        starts("Posición Y: ", "Y position: ")?.let { return it }
        starts("Orientación: ", "Angle: ")?.let { return it }
        starts("Vértice inicial: ", "Start vertex: ")?.let { return it }
        starts("Vértice final: ", "End vertex: ")?.let { return it }
        starts("Mapa: ", "Map: ")?.let { return it }
        starts("Sector #", "Sector #")?.let { return it }
        starts("Inspeccionar sector #", "Inspect sector #")?.let { return it }
        starts("Sectores de ", "Sectors of ")?.let { return it }
        starts("Suelo: ", "Floor: ")?.let { return it }
        starts("Techo: ", "Ceiling: ")?.let { return it }
        starts("Iluminación: ", "Light level: ")?.let { return it }
        starts("Altura del suelo: ", "Floor height: ")?.let { return it }
        starts("Altura del techo: ", "Ceiling height: ")?.let { return it }
        starts("Textura del suelo: ", "Floor texture: ")?.let { return it }
        starts("Textura del techo: ", "Ceiling texture: ")?.let { return it }
        starts("Tag: ", "Tag: ")?.let { return it }
        starts("Especial: ", "Special: ")?.let { return it }
        starts("Lado frontal: ", "Front side: ")?.let { return it }
        starts("Lado posterior: ", "Back side: ")?.let { return it }
        starts("Flags: ", "Flags: ")?.let { return it }
        starts("Reproductor MIDI: ", "MIDI player: ")?.let { return it }
        starts("Vista previa 2D · ", "2D preview · ")?.let { return it }
        starts("Vista previa de ", "Preview of ")?.let { return it }
        Regex("^(\\\\d+) cambio\\\\(s\\\\) pendiente\\\\(s\\\\)\\\\. Usa «Guardar cambios» en el menú lateral\\\\.$")
            .matchEntire(source)?.let { return "${it.groupValues[1]} pending change(s). Use “Save changes” in the side drawer." }
        Regex("^Cambio descartado\\\\. Quedan (\\\\d+) cambio\\\\(s\\\\) pendiente\\\\(s\\\\)\\\\.$")
            .matchEntire(source)?.let { return "Change discarded. ${it.groupValues[1]} pending change(s) remain." }
        Regex("^Se descartaron (\\\\d+) cambio\\\\(s\\\\) pendiente\\\\(s\\\\)\\\\.$")
            .matchEntire(source)?.let { return "Discarded ${it.groupValues[1]} pending change(s)." }
        Regex("^Se guardaron (\\\\d+) cambio\\\\(s\\\\)\\\\. Respaldo: (.+)$")
            .matchEntire(source)?.let { return "Saved ${it.groupValues[1]} change(s). Backup: ${it.groupValues[2]}" }
        Regex("^Se guardaron (\\\\d+) cambio\\\\(s\\\\) en el archivo original\\\\.$")
            .matchEntire(source)?.let { return "Saved ${it.groupValues[1]} change(s) to the original archive." }
        Regex("^Sector #(\\\\d+) modificado\\\\. El cambio quedó pendiente de guardar\\\\.$")
            .matchEntire(source)?.let { return "Sector #${it.groupValues[1]} modified. The change is pending save." }
        starts("Textura elegida: ", "Selected texture: ")?.let { return it }
        starts("Propiedades del sector #", "Sector properties #")?.let { return it }
        starts("Editar sector #", "Edit sector #")?.let { return it }
        if (source.startsWith("• ")) return "• " + resolve(context, source.removePrefix("• "))
        if (" · " in source) {
            val first = source.substringBefore(" · ")
            resources[first]?.let { return context.getString(it) + source.removePrefix(first) }
        }
        if (source == "Inicio / marcador") return "Start / marker"
        if (source.startsWith("IWAD base cargados (")) return source.replace("IWAD base cargados (", "Base IWADs loaded (")
            .replace("): ", "): ")
        if (source == "El complemento está procesando la pista.") return "The add-on is processing the track."
        if (source.endsWith(" perdió temporalmente la conexión. Android está intentando reiniciar el complemento; el vínculo se mantiene.")) {
            val engine = source.removeSuffix(" perdió temporalmente la conexión. Android está intentando reiniciar el complemento; el vínculo se mantiene.")
            return "$engine temporarily lost its connection. Android is trying to restart the add-on; the binding is being retained."
        }
        if (source.startsWith("Android invalidó varias veces el vínculo con ")) {
            return "Android invalidated the FluidSynth binding several times. " + source.removePrefix("Android invalidó varias veces el vínculo con ")
        }
        if (source.endsWith(" no publicó un servicio de audio disponible.")) {
            return source.removeSuffix(" no publicó un servicio de audio disponible.") + " did not publish an available audio service."
        }
        if (source.startsWith("Android inició ")) return "Android started " + source.removePrefix("Android inició ")
        if (source.startsWith("Android rechazó el inicio o el permiso del servicio ")) {
            return "Android rejected the start or permission for service " + source.removePrefix("Android rechazó el inicio o el permiso del servicio ")
        }
        if (source.startsWith("El servicio se enlazó, pero no respondió al PING de Messenger")) {
            return source.replace("El servicio se enlazó, pero no respondió al PING de Messenger", "The service bound, but did not answer the Messenger PING")
                .replace("No se ha enviado todavía el archivo MIDI.", "The MIDI file has not been sent yet.")
        }
        if (source.startsWith("Orden PLAY enviada; esperando que FluidSynth informe su primera etapa.")) {
            return "PLAY command sent; waiting for FluidSynth's first progress update."
        }
        if (source.startsWith("Reproducción detenida durante la reconexión.")) {
            return "Playback stopped while reconnecting."
        }
        if (source.endsWith(" no está conectado.")) {
            return source.removeSuffix(" no está conectado.") + " is not connected."
        }
        if (source.startsWith("No se pudo enviar los archivos requeridos al complemento.")) {
            return "Could not send the required files to the add-on."
        }
        if (source == "Solicitando pausa a FluidSynth…") return "Requesting FluidSynth pause…"
        if (source == "Solicitando reanudación a FluidSynth…") return "Requesting FluidSynth resume…"
        if (source == "Reproducción musical detenida.") return "Music playback stopped."
        if (source.endsWith(": música en pausa.")) return source.removeSuffix(": música en pausa.") + ": music paused."
        if (source.endsWith(" se desconectó. Android está intentando reiniciar el complemento.")) {
            return source.removeSuffix(" se desconectó. Android está intentando reiniciar el complemento.") +
                " disconnected. Android is trying to restart the add-on."
        }
        if (source.endsWith(" está preparando el motor de audio.")) {
            return source.removeSuffix(" está preparando el motor de audio.") + " is preparing the audio engine."
        }
        if (source.startsWith("El complemento ") && source.endsWith(" informó un error.")) {
            return "The add-on " + source.removePrefix("El complemento ").removeSuffix(" informó un error.") + " reported an error."
        }
        if (source.endsWith(" necesita un SoundFont .sf2. Selecciónalo en Ajustes de audio.")) {
            return source.removeSuffix(" necesita un SoundFont .sf2. Selecciónalo en Ajustes de audio.") +
                " requires a .sf2 SoundFont. Select one in Audio settings."
        }
        Regex("^Se encontraron (\\d+) texturas\\. Pulsa «Elegir textura» para explorarlas\\.$").matchEntire(source)?.let {
            return "Found ${it.groupValues[1]} textures. Tap “Choose texture” to browse them."
        }
        Regex("^(\\d+) vértices · (\\d+) líneas · (\\d+) objetos · (\\d+) sectores\\.$").matchEntire(source)?.let {
            return "${it.groupValues[1]} vertices · ${it.groupValues[2]} lines · ${it.groupValues[3]} objects · ${it.groupValues[4]} sectors."
        }
        if (source.startsWith("Líneas ignoradas por referencias no válidas: "))
            return "Lines skipped due to invalid references: " + source.removePrefix("Líneas ignoradas por referencias no válidas: ")
        if (source.startsWith("Formato gráfico no compatible: "))
            return "Unsupported graphic format: " + source.removePrefix("Formato gráfico no compatible: ")
        if (source.endsWith(" supera el límite de lectura."))
            return source.removeSuffix(" supera el límite de lectura.") + " exceeds the read limit."
        if (source.startsWith("Vista previa con la paleta de "))
            return "Preview using the palette from " + source.removePrefix("Vista previa con la paleta de ")
        if (source.startsWith("Textura compuesta "))
            return source.replace("Textura compuesta ", "Composite texture ")
                .replace(" Todos los parches se encontraron y se decodificaron.", " All patches were found and decoded.")
        if (source.startsWith("Pista lista para exportar."))
            return "Track ready to export. Select a .sf2 SoundFont to play it here."
        starts("Especial de sector ", "Sector special ")?.let { return it }
        starts("No se pudo localizar el marcador ", "Could not locate map marker ")?.let { return it }
        if (source.startsWith("Android inició el paquete, pero no pudo enlazar el servicio FluidSynth.")) {
            return "Android started the package but could not bind the FluidSynth service." +
                source.removePrefix("Android inició el paquete, pero no pudo enlazar el servicio FluidSynth.")
        }
        if (source.startsWith("No se pudo iniciar automáticamente el servicio FluidSynth.")) {
            return "Could not automatically start the FluidSynth service." +
                source.removePrefix("No se pudo iniciar automáticamente el servicio FluidSynth.")
        }
        if (source.startsWith("No se pudo comprobar el canal Messenger de ")) {
            return "Could not verify the Messenger channel for " +
                source.removePrefix("No se pudo comprobar el canal Messenger de ")
        }
        if (source.startsWith("Android tampoco pudo consultar el componente: ")) {
            return "Android could not query the service component either: " +
                source.removePrefix("Android tampoco pudo consultar el componente: ")
        }
        if (source.startsWith("Error al iniciar o enlazar con FluidSynth: ")) {
            return "Error starting or binding FluidSynth: " +
                source.removePrefix("Error al iniciar o enlazar con FluidSynth: ")
        }
        if (source.startsWith("Android rechazó el inicio o el permiso del servicio ")) {
            return "Android rejected the start or permission for service " +
                source.removePrefix("Android rechazó el inicio o el permiso del servicio ")
        }
        if (source.startsWith("No se pudo enviar los archivos requeridos al complemento.")) {
            return "Could not send the required files to the add-on."
        }
        if (source.startsWith("Android no pudo abrir el SoundFont seleccionado.")) {
            return "Android could not open the selected SoundFont."
        }
        if (source.startsWith("Archivo sobrescrito. Respaldo: "))
            return "Archive overwritten. Backup: " + source.removePrefix("Archivo sobrescrito. Respaldo: ")
        if (source.startsWith("Reproduciendo MIDI con "))
            return "Playing MIDI with " + source.removePrefix("Reproduciendo MIDI con ")
        if (source.startsWith("Preparando ") && source.endsWith("…"))
            return "Preparing " + source.removePrefix("Preparando ").removeSuffix("…") + "…"
        if (source.startsWith("El complemento ") && source.endsWith(" informó un error."))
            return "The add-on " + source.removePrefix("El complemento ").removeSuffix(" informó un error.") + " reported an error."
        if (source.startsWith("No se pudo iniciar el complemento "))
            return "Could not start the add-on " + source.removePrefix("No se pudo iniciar el complemento ")
        if (source.startsWith("Android no pudo abrir "))
            return "Android could not open " + source.removePrefix("Android no pudo abrir ")
        if (source.startsWith("No se pudo enlazar con FluidSynth."))
            return "Could not bind to FluidSynth. " + source.removePrefix("No se pudo enlazar con FluidSynth.")
        if (source.startsWith("FluidSynth no confirmó el inicio"))
            return source.replace("FluidSynth no confirmó el inicio", "FluidSynth did not confirm playback start")
                .replace("Última etapa:", "Last stage:")
        if (source.startsWith("Falló la etapa «"))
            return source.replace("Falló la etapa «", "Stage failed: “").replace("»: ", "”: ")
        return source
    }
}

@Composable
fun lfText(source: String): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val languageTag = configuration.locales[0].toLanguageTag()
    return remember(source, languageTag) { LumpForgeText.resolve(context, source) }
}

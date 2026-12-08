package app.crate.scanner.data.local

import androidx.room.TypeConverter
import kotlinx.serialization.json.Json

private val converterJson = Json { ignoreUnknownKeys = true }

/** Small lists stored as JSON text. Serializers live in function bodies so Room's KSP pass doesn't need them. */
class Converters {
    @TypeConverter fun fromStrings(v: List<String>): String = converterJson.encodeToString(v)
    @TypeConverter fun toStrings(v: String): List<String> = converterJson.decodeFromString(v)
    @TypeConverter fun fromLabels(v: List<LabelRef>): String = converterJson.encodeToString(v)
    @TypeConverter fun toLabels(v: String): List<LabelRef> = converterJson.decodeFromString(v)
    @TypeConverter fun fromFormats(v: List<FormatRef>): String = converterJson.encodeToString(v)
    @TypeConverter fun toFormats(v: String): List<FormatRef> = converterJson.decodeFromString(v)
    @TypeConverter fun fromFieldValues(v: Map<Long, String>): String = converterJson.encodeToString(v)
    @TypeConverter fun toFieldValues(v: String): Map<Long, String> = converterJson.decodeFromString(v)
}

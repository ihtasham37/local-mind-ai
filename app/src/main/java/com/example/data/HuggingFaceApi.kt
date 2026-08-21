package com.example.data

import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class HFModel(
    val _id: String,
    val id: String,
    val downloads: Int,
    val tags: List<String>? = null
)

@JsonClass(generateAdapter = true)
data class HFModelDetails(
    val id: String,
    val siblings: List<HFSibling>?
)

@JsonClass(generateAdapter = true)
data class HFSibling(
    val rfilename: String
)

interface HuggingFaceApi {
    @GET("api/models")
    suspend fun searchModels(
        @Query("search") search: String = "",
        @Query("filter") filter: String = "gguf",
        @Query("sort") sort: String = "downloads",
        @Query("direction") direction: Int = -1,
        @Query("limit") limit: Int = 20
    ): List<HFModel>

    @GET("api/models/{modelId}")
    suspend fun getModelDetails(
        @Path("modelId", encoded = true) modelId: String
    ): HFModelDetails
}

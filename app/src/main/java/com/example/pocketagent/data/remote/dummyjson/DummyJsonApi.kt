package com.example.pocketagent.data.remote.dummyjson

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The DummyJSON endpoints the agent's tools call (Phase 4, design D7). Paths are relative to
 * `AppConfig.dummyJsonBaseUrl` (`https://dummyjson.com/`). DummyJSON needs no key.
 *
 * `select` asks DummyJSON for only the listed fields (plus `id`), which keeps tool results, and so
 * the tokens the model reads, small. A non-2xx status is thrown as `retrofit2.HttpException`.
 */
interface DummyJsonApi {
    /** `GET products/search?q=&limit=&select=`: products whose title or description match [query]. */
    @GET("products/search")
    suspend fun searchProducts(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("select") select: String,
    ): ProductSearchResponseDto

    /** `GET users/{id}?select=`: one user; HTTP 404 when there is no user with that id. */
    @GET("users/{id}")
    suspend fun getUser(
        @Path("id") id: Int,
        @Query("select") select: String,
    ): UserDto

    /**
     * `POST carts/add`: a new cart for one user (Phase 6). DummyJSON only simulates it: it returns
     * the cart but stores nothing. An unknown user is HTTP 404; an unknown product is left out of
     * the returned cart's `products`.
     */
    @POST("carts/add")
    suspend fun addToCart(
        @Body body: AddToCartRequestDto,
    ): CartDto
}

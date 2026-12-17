package com.example.pocketagent.data.remote.dummyjson

import kotlinx.serialization.Serializable

/*
 * DummyJSON's wire format, only the fields the tools use. The shared Json ignores every other
 * field, which is also why a user's sample password, SSN or bank card can never be read into
 * these classes (spec agent-tools, "Sensitive fields are never returned").
 */

/** Body of `products/search`. [total] counts every match, not only the [products] returned. */
@Serializable
data class ProductSearchResponseDto(
    val products: List<ProductDto> = emptyList(),
    val total: Int = 0,
)

/** One product. Some DummyJSON products (groceries, for example) have no brand. */
@Serializable
data class ProductDto(
    val id: Int,
    val title: String,
    val price: Double,
    val category: String? = null,
    val brand: String? = null,
    val rating: Double? = null,
    val stock: Int? = null,
)

/** One user, with only the public profile fields the `get_user` tool returns. */
@Serializable
data class UserDto(
    val id: Int,
    val firstName: String,
    val lastName: String,
    val age: Int? = null,
    val email: String? = null,
    val company: CompanyDto? = null,
)

/** The user's employer: only its name and the user's job title (the address is not modelled). */
@Serializable
data class CompanyDto(
    val name: String? = null,
    val title: String? = null,
)

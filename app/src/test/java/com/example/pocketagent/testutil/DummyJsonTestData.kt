package com.example.pocketagent.testutil

/*
 * Response bodies recorded from the live DummyJSON API (trimmed), for MockWebServer tests.
 */

/** `products/search?q=phone&limit=5&select=...`; 23 products match in total. */
const val PRODUCT_SEARCH_BODY =
    """{"products":[
    {"id":101,"title":"Apple AirPods Max Silver","price":549.99,"category":"mobile-accessories",
     "brand":"Apple","rating":3.47,"stock":59},
    {"id":104,"title":"Apple iPhone Charger","price":19.99,"category":"mobile-accessories",
     "brand":"Apple","rating":4.15,"stock":31},
    {"id":121,"title":"iPhone 5s","price":199.99,"category":"smartphones","brand":"Apple","rating":2.83,"stock":25}
    ],"total":23,"skip":0,"limit":3}"""

/** `products/search?q=zzzz`: nothing matches. */
const val EMPTY_SEARCH_BODY = """{"products":[],"total":0,"skip":0,"limit":0}"""

/**
 * A full DummyJSON user, as `users/5` returns it without `select`, including the sample
 * sensitive fields that must never reach the model.
 */
const val FULL_USER_BODY =
    """{"id":5,"firstName":"Emma","lastName":"Miller","maidenName":"Johnson","age":31,"gender":"female",
    "email":"emma.miller@x.dummyjson.com","phone":"+30 491-345-8956","username":"emmaj","password":"emmajpass",
    "birthDate":"1994-6-13","ip":"117.180.56.50","macAddress":"47:fa:41:18:ec:eb",
    "bank":{"cardExpire":"05/26","cardNumber":"3693244291262434","cardType":"Visa","currency":"EUR","iban":"GB1234"},
    "company":{"department":"Human Resources","name":"Graham - Gulgowski","title":"Quality Assurance Engineer",
    "address":{"address":"1460 Sixth Street","city":"San Antonio","state":"Idaho","postalCode":"21965"}},
    "ssn":"144-104-4462","token":"eyJ.secret","userAgent":"Mozilla/5.0","role":"admin"}"""

/** DummyJSON's 404 body for an unknown user id. */
const val USER_NOT_FOUND_BODY = """{"message":"User with id '999' not found"}"""

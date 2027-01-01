package com.dn0ne.player.app.domain.result

sealed interface DataError: Error {
    enum class Network: DataError {
        BadRequest,
        Unauthorized,
        Forbidden,
        NotFound,
        RequestTimeout,
        QuotaExceeded,

        InternalServerError,
        ServiceUnavailable,

        ParseError,
        NoInternet,
        Unknown
    }

    enum class Local: DataError {
        NoReadPermission,
        NoWritePermission,
        FailedToRead,
        FailedToWrite,
        Unknown
    }
}
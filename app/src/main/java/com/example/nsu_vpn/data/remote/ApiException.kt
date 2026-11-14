package com.example.nsu_vpn.data.remote



class ApiException(val statusCode: Int, message: String) : RuntimeException(message)

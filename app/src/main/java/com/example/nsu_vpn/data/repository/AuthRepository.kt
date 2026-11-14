package com.example.nsu_vpn.data.repository

import com.example.nsu_vpn.data.remote.BackendApi
import com.example.nsu_vpn.model.AuthSession

class AuthRepository(private val api: BackendApi) {
    suspend fun signIn(username: String, password: String): AuthSession = api.login(username, password)
    suspend fun signUp(username: String, password: String): AuthSession = api.signup(username, password)
    suspend fun signOut(token: String) = api.logout(token)
}

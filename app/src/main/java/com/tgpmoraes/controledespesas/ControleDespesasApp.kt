package com.tgpmoraes.controledespesas

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth

class ControleDespesasApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)

        // Login anônimo: o app não tem tela de autenticação (uso pessoal,
        // um usuário só), mas o Firestore exige uma sessão autenticada nas
        // regras de segurança (veja firestore.rules), para não ficar aberto
        // para qualquer pessoa com a referência do projeto. O login é
        // criado uma única vez por instalação e depois fica salvo no
        // dispositivo — nas próximas aberturas do app, currentUser já
        // vem preenchido.
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            auth.signInAnonymously()
                .addOnSuccessListener {
                    Log.d("ControleDespesasApp", "Login anônimo criado: ${it.user?.uid}")
                }
                .addOnFailureListener {
                    Log.e("ControleDespesasApp", "Falha no login anônimo", it)
                }
        }
    }
}

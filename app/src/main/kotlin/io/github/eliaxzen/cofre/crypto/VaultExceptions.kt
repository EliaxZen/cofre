package io.github.eliaxzen.cofre.crypto

class InvalidVaultException(
    msg: String,
) : Exception(msg)

class WrongPasswordOrCorruptException : Exception("Senha incorreta ou arquivo danificado")

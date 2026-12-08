package dev.whsp.ui.common

/**
 * What the person was doing when something was refused, which decides what some refusals mean (the web's `Doing`). [Post] is a
 * test posted to a webhook topic's URL, where an unknown topic means the URL stopped working, not that the topic went.
 */
enum class Doing { SignIn, SignUp, Vault, Send, Post, Delete, DeleteAccount, Load, RemoveDevice }

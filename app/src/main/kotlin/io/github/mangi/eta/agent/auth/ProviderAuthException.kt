package io.github.mangi.eta.agent.auth

/** OAuth 授权流程的带码异常；code 为稳定机器码，message 为用户可见文案。 */
internal class ProviderAuthException(val code: String, message: String) : RuntimeException(message)

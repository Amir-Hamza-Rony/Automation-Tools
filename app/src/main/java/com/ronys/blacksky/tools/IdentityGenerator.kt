package com.ronys.blacksky.tools

import java.security.SecureRandom

object IdentityGenerator {

    private val firstNames = arrayOf("Ava", "Liam", "Noah", "Mia", "Ethan", "Sofia", "Lucas", "Amara", "Kai", "Ivy", "Owen", "Nina")
    private val lastNames = arrayOf("Bennett", "Garcia", "Kim", "Novak", "Silva", "Tanaka", "Muller", "Rossi", "Dubois", "Singh", "Larsen", "Moreau")
    private val lower = "abcdefghijklmnopqrstuvwxyz"
    private val upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val digits = "0123456789"
    private val symbols = "!@#$%^&*"
    private val all = lower + upper + digits + symbols
    private val random = SecureRandom()

    fun randomName(): String = randomNameFrom(firstNames) + " " + randomNameFrom(lastNames)

    fun randomNames(count: Int = 1): List<String> {
        require(count > 0) { "count must be positive" }
        return List(count) { randomName() }
    }

    fun randomPassword(length: Int = 16): String {
        require(length >= 8) { "length must be at least 8" }
        val sb = StringBuilder()
        sb.append(randomChar(lower))
        sb.append(randomChar(upper))
        sb.append(randomChar(digits))
        sb.append(randomChar(symbols))
        repeat(length - 4) { sb.append(randomChar(all)) }
        val chars = sb.toString().toCharArray()
        for (i in chars.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    private fun randomNameFrom(list: Array<String>): String = list[random.nextInt(list.size)]

    private fun randomChar(alphabet: String): Char = alphabet[random.nextInt(alphabet.length)]
}

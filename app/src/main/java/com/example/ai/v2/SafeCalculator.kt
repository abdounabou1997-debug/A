package com.example.ai.v2

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/**
 * Small recursive-descent arithmetic evaluator for the `calculate` tool. It never uses eval or
 * reflection: only numbers, + - * / ^, "mod", "of", postfix %, parentheses, a few functions and
 * the constants pi and e. Pure Kotlin so it is unit-tested.
 */
object SafeCalculator {

    private const val MAX_LENGTH = 200
    private const val MAX_DEPTH = 40

    fun evaluate(expression: String): Result<Double> {
        val text = expression.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Nothing to calculate."))
        if (text.length > MAX_LENGTH) return Result.failure(IllegalArgumentException("Expression is too long."))
        return try {
            val parser = Parser(tokenize(text))
            val value = parser.parseAll()
            if (value.isNaN() || value.isInfinite()) {
                Result.failure(ArithmeticException("That result is not a finite number."))
            } else {
                Result.success(value)
            }
        } catch (e: ArithmeticException) {
            Result.failure(e)
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }
    }

    fun format(value: Double): String {
        val abs = Math.abs(value)
        if (abs != 0.0 && (abs >= 1e15 || abs < 1e-6)) {
            return String.format(Locale.US, "%.6e", value)
        }
        return BigDecimal(value).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    private sealed interface Token {
        data class Num(val value: Double) : Token
        data class Word(val text: String) : Token
        data class Op(val symbol: Char) : Token
    }

    private fun tokenize(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < text.length && text[i + 1].isDigit()) -> {
                    val start = i
                    var seenDot = false
                    while (i < text.length && (text[i].isDigit() || (text[i] == '.' && !seenDot))) {
                        if (text[i] == '.') seenDot = true
                        i++
                    }
                    val number = text.substring(start, i).toDoubleOrNull()
                        ?: throw IllegalArgumentException("Couldn't read the number '${text.substring(start, i)}'.")
                    tokens += Token.Num(number)
                }
                c.isLetter() -> {
                    val start = i
                    while (i < text.length && text[i].isLetter()) i++
                    tokens += Token.Word(text.substring(start, i).lowercase(Locale.US))
                }
                c == '×' -> { tokens += Token.Op('*'); i++ }
                c == '÷' -> { tokens += Token.Op('/'); i++ }
                c == '−' -> { tokens += Token.Op('-'); i++ }
                c in "+-*/^()%," -> { tokens += Token.Op(c); i++ }
                else -> throw IllegalArgumentException("Unexpected character '$c'.")
            }
        }
        return tokens
    }

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0
        private var depth = 0

        fun parseAll(): Double {
            val value = parseExpr()
            if (pos != tokens.size) throw IllegalArgumentException("Unexpected '${describe(tokens[pos])}'.")
            return value
        }

        private fun describe(t: Token): String = when (t) {
            is Token.Num -> t.value.toString()
            is Token.Word -> t.text
            is Token.Op -> t.symbol.toString()
        }

        private fun peek(): Token? = tokens.getOrNull(pos)
        private fun isOp(c: Char) = (peek() as? Token.Op)?.symbol == c
        private fun isWord(w: String) = (peek() as? Token.Word)?.text == w

        private fun enter() {
            if (++depth > MAX_DEPTH) throw IllegalArgumentException("Expression is nested too deeply.")
        }
        private fun leave() { depth-- }

        private fun parseExpr(): Double {
            enter()
            var left = parseTerm()
            while (true) {
                left = when {
                    isOp('+') -> { pos++; left + parseTerm() }
                    isOp('-') -> { pos++; left - parseTerm() }
                    else -> break
                }
            }
            leave()
            return left
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (true) {
                left = when {
                    isOp('*') || isWord("of") -> { pos++; left * parseUnary() }
                    isOp('/') -> {
                        pos++
                        val right = parseUnary()
                        if (right == 0.0) throw ArithmeticException("Can't divide by zero.")
                        left / right
                    }
                    isWord("mod") -> {
                        pos++
                        val right = parseUnary()
                        if (right == 0.0) throw ArithmeticException("Can't divide by zero.")
                        left % right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseUnary(): Double {
            enter()
            val value = when {
                isOp('-') -> { pos++; -parseUnary() }
                isOp('+') -> { pos++; parseUnary() }
                else -> parsePower()
            }
            leave()
            return value
        }

        private fun parsePower(): Double {
            val base = parsePostfix()
            if (isOp('^')) {
                pos++
                return Math.pow(base, parseUnary())
            }
            return base
        }

        private fun parsePostfix(): Double {
            var value = parsePrimary()
            while (isOp('%')) {
                pos++
                value /= 100.0
            }
            return value
        }

        private fun parsePrimary(): Double {
            val token = peek() ?: throw IllegalArgumentException("The expression ends too early.")
            pos++
            return when (token) {
                is Token.Num -> token.value
                is Token.Op -> {
                    if (token.symbol != '(') throw IllegalArgumentException("Unexpected '${token.symbol}'.")
                    val inner = parseExpr()
                    if (!isOp(')')) throw IllegalArgumentException("Missing closing parenthesis.")
                    pos++
                    inner
                }
                is Token.Word -> when (token.text) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> {
                        if (!isOp('(')) throw IllegalArgumentException("Unknown word '${token.text}'.")
                        pos++
                        val arg = parseExpr()
                        if (!isOp(')')) throw IllegalArgumentException("Missing closing parenthesis.")
                        pos++
                        applyFunction(token.text, arg)
                    }
                }
            }
        }

        private fun applyFunction(name: String, x: Double): Double = when (name) {
            "sqrt" -> if (x < 0) throw ArithmeticException("Can't take the square root of a negative number.") else Math.sqrt(x)
            "abs" -> Math.abs(x)
            "round" -> Math.round(x).toDouble()
            "floor" -> Math.floor(x)
            "ceil" -> Math.ceil(x)
            "ln" -> if (x <= 0) throw ArithmeticException("ln needs a positive number.") else Math.log(x)
            "log" -> if (x <= 0) throw ArithmeticException("log needs a positive number.") else Math.log10(x)
            "sin" -> Math.sin(x)
            "cos" -> Math.cos(x)
            "tan" -> Math.tan(x)
            else -> throw IllegalArgumentException("Unknown function '$name'.")
        }
    }
}

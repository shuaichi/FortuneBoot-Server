package com.fortuneboot.infrastructure.config.captcha;

import java.security.SecureRandom;

/**
 * 数学算术验证码生成器（使用密码学安全的 {@link SecureRandom}，兼容 GraalVM Native Image）。
 *
 * @author valarchie
 */
public class CaptchaMathTextCreator {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String getText() {
        int x = SECURE_RANDOM.nextInt(13);
        int y = SECURE_RANDOM.nextInt(13);
        Operand[] operands = Operand.values();
        Operand randomOperand = operands[SECURE_RANDOM.nextInt(operands.length)];

        StringBuilder mathExpression = new StringBuilder();
        int result = randomOperand.generateMathExpression(x, y, mathExpression);

        mathExpression.append("=?@").append(result);
        return mathExpression.toString();
    }

    enum Operand {
        /**
         * 加减乘除操作，用来生成验证码的图片表达式
         */
        ADD {
            @Override
            public int generateMathExpression(int x, int y, StringBuilder expression) {
                expression.append(x).append("+").append(y);
                return x + y;
            }
        },
        MINUS {
            @Override
            public int generateMathExpression(int x, int y, StringBuilder expression) {
                expression.append(Math.max(x, y)).append("-").append(Math.min(x, y));
                return Math.abs(x - y);
            }
        },
        MULTIPLE {
            @Override
            public int generateMathExpression(int x, int y, StringBuilder expression) {
                expression.append(x).append("*").append(y);
                return x * y;
            }
        },
        DIVIDE {
            @Override
            public int generateMathExpression(int x, int y, StringBuilder expression) {
                if (x != 0 && y % x == 0) {
                    expression.append(y).append("/").append(x);
                    return y / x;
                }
                return Operand.ADD.generateMathExpression(x, y, expression);
            }
        };

        public abstract int generateMathExpression(int x, int y, StringBuilder expression);
    }
}

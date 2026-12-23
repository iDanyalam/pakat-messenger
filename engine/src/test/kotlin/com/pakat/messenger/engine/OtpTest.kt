package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpTest {
    @Test fun persianCode() = assertEquals("482913", Otp.extract("کد تایید شما: ۴۸۲۹۱۳\nاین کد را در اختیار دیگران قرار ندهید"))
    @Test fun englishCode() = assertEquals("7731", Otp.extract("Your verification code is 7731"))
    @Test fun codeBeforeWords() = assertEquals("55120", Otp.extract("55120 کد ورود شما به اپلیکیشن"))
    @Test fun dynamicPassword() = assertEquals("918273", Otp.extract("بانک ملت\nمبلغ 1,500,000 ریال\nرمز پویا: 918273"))
    @Test fun bankNoCode() = assertNull(Otp.extract("واریز 2500000 ریال مانده 12000000"))
    @Test fun plainText() = assertNull(Otp.extract("سلام فردا ساعت ۱۰ میبینمت"))
}

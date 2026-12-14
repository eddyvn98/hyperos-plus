package com.hyperosplus.app.ai

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ContactDialPolicyTest{
  private val only=ContactDialOption(1,"Đăng Thử","+1 (202) 555-0101","Di động",canonicalNumber="+12025550101")

  @Test fun oneMatchingNameAndNumberCanOpenWithoutASelection(){
    val resolved=ContactDialPolicy.resolve("Dang Thu",listOf(only)) as ContactDialResult.Ready
    assertEquals("+12025550101",resolved.option.number)
  }

  @Test fun differentContactsOrNumbersAlwaysRequireSelection(){
    val differentContact=only.copy(contactId=2,number="+12025550102",canonicalNumber="+12025550102")
    val secondNumber=only.copy(number="+12025550103",canonicalNumber="+12025550103",type="Công việc")
    assertEquals(2,(ContactDialPolicy.resolve(only.name,listOf(only,differentContact)) as ContactDialResult.Choose).options.size)
    assertEquals(2,(ContactDialPolicy.resolve(only.name,listOf(only,secondNumber)) as ContactDialResult.Choose).options.size)
    assertEquals(2,(ContactDialPolicy.resolve(only.name,listOf(only,only.copy(contactId=40))) as ContactDialResult.Choose).options.size)
  }

  @Test fun abbreviatedOrAccentAmbiguousNamesRequireSelection(){
    val accented=only.copy(contactId=2,name="Đặng Thư",number="+12025550104",canonicalNumber="+12025550104")
    assertTrue(ContactDialPolicy.resolve("Thử",listOf(only)) is ContactDialResult.Choose)
    assertTrue(ContactDialPolicy.resolve("Dang Thu",listOf(only,accented)) is ContactDialResult.Choose)
    assertTrue(ContactDialPolicy.resolve(only.name,listOf(accented)) is ContactDialResult.Choose)
    assertEquals(ContactDialResult.NoMatch,ContactDialPolicy.resolve("Đăng",listOf(only.copy(name="ĐăngKý"))))
  }

  @Test fun duplicateFormatsWithinOneContactDoNotManufactureAmbiguity(){
    val duplicate=only.copy(number="+1-202-555-0101")
    assertTrue(ContactDialPolicy.resolve(only.name,listOf(only,duplicate)) is ContactDialResult.Ready)
    assertEquals(ContactDialResult.TooMany,ContactDialPolicy.resolve(only.name,listOf(only),overflow=true))
  }

  @Test fun nonDialableSyntaxAndInventedTargetsFailClosed(){
    assertNull(ContactDialPolicy.dialable("+12025550101,234"))
    assertNull(ContactDialPolicy.dialable("*123#"))
    assertNull(ContactDialPolicy.dialable("tel:+12025550101"))
    assertFalse(ContactDialPolicy.explicitlyNamed("Bình","Gọi Đăng Thử"))
    assertFalse(ContactDialPolicy.explicitlyNamed("Lan","Gọi Lanh"))
    assertTrue(ContactDialPolicy.explicitlyNamed("Đăng Thử","Gọi bạn Đăng Thử nhé"))
    assertFalse(ContactDialPolicy.explicitlyNamed("Dang Thu","Gọi Đăng Thử"))
    assertFalse(ContactDialPolicy.explicitlyNamed("Đặng Thư","Gọi Đăng Thử"))
    assertFalse(ContactDialPolicy.validName("+12025550101"))
  }

  @Test fun namedCallUsesStrictFunctionWithoutPhoneNumberAndNumericDialIsUnchanged(){
    fun payload(name:String,args:JSONObject)=JSONObject().put("message",JSONObject().put("tool_calls",JSONArray().put(
      JSONObject().put("type","function").put("function",JSONObject().put("name",name).put("arguments",args)))))
    assertEquals(listOf(PhoneAction.DialContact("Đăng Thử")),DashScopeClient.parsePhoneToolCalls(
      payload("dial_contact",JSONObject().put("name","Đăng Thử"))))
    assertTrue(DashScopeClient.parsePhoneToolCalls(
      payload("dial_contact",JSONObject().put("name","Đăng Thử").put("number","2025550101")),recoverInvalid=true).single() is PhoneAction.InvalidTool)
    assertEquals(listOf(PhoneAction.Dial("2025550101")),DashScopeClient.parsePhoneToolCalls(
      payload("dial",JSONObject().put("number","2025550101"))))
  }
}

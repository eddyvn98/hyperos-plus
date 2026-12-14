package com.hyperosplus.app.ai

internal object MimiVoicePreferences{
  const val DEFAULT_SPEED=2f
  const val DEFAULT_VOICE="Tina"
  val speeds=listOf(.75f,1f,1.25f,1.5f,1.75f,2f)
  val voices=linkedMapOf("Hana" to "Nữ Việt Nam, trưởng thành","Tina" to "Ấm áp, thân thiện",
    "Serena" to "Nữ trẻ, dịu dàng","Maia" to "Nhẹ nhàng","Roya" to "Nữ năng động",
    "Ethan" to "Trẻ trung, năng động","Harvey" to "Trầm, ấm","Andre" to "Nam, tự nhiên")
  fun speed(value:Float)=if(value in speeds)value else DEFAULT_SPEED
  fun voice(value:String?)=if(value!=null&&value in voices)value else DEFAULT_VOICE
  fun speedLabel(value:Float)=value.toString().removeSuffix(".0")+"×"
}

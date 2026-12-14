package com.hyperosplus.app.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import java.text.Normalizer
import java.util.Locale

internal data class ContactDialOption(
  val contactId:Long,val name:String,val number:String,val type:String="",val canonicalNumber:String=number
)

internal sealed interface ContactDialResult {
  data object NoMatch:ContactDialResult
  data object TooMany:ContactDialResult
  data object Unavailable:ContactDialResult
  data class Ready(val option:ContactDialOption):ContactDialResult
  data class Choose(val options:List<ContactDialOption>):ContactDialResult
}

/** On-device validation/ranking of an explicit, model-selected contact lookup. Not an intent classifier. */
internal object ContactDialPolicy {
  const val MAX_NAME=80
  const val MAX_ROWS=100
  const val MAX_CHOICES=16
  private val marks=Regex("\\p{M}+")
  private val separators=Regex("[^\\p{L}\\p{N}]+")
  private val phoneFormatting=Regex("[\\s().-]")

  fun normalized(name:String):String = Normalizer.normalize(name,Normalizer.Form.NFD)
    .replace(marks,"").lowercase(Locale.ROOT).replace('đ','d').replace(separators," ").trim()

  private fun spelling(name:String)=Normalizer.normalize(name,Normalizer.Form.NFC)
    .lowercase(Locale.ROOT).replace(separators," ").trim()

  fun validName(value:String):Boolean{
    if(value.length !in 1..MAX_NAME)return false
    val spelling=Normalizer.normalize(value,Normalizer.Form.NFC)
    return spelling.any(Char::isLetter) && spelling.all{it.isLetterOrDigit()||it in " .'-’"}
  }

  /** Do not browse contacts for a name inserted by the model or recovered from unrelated history. */
  fun explicitlyNamed(name:String,request:String)=validName(name) &&
    (" "+normalized(request)+" ").contains(" "+normalized(name)+" ")

  /** Only documented formatting is stripped. Pause/extension/USSD/URI syntax is rejected. */
  fun dialable(value:String):String? = value.takeIf{it.length in 1..64}
    ?.replace(phoneFormatting,"")?.takeIf(AiPolicy::validPhone)

  fun resolve(name:String,rows:List<ContactDialOption>,overflow:Boolean=false):ContactDialResult{
    if(!validName(name))return ContactDialResult.NoMatch
    if(overflow)return ContactDialResult.TooMany
    val query=normalized(name)
    val candidates=rows.mapNotNull { row ->
      val contact=normalized(row.name)
      val number=dialable(row.number)
      if (number==null || !(" "+contact+" ").contains(" "+query+" ")) null
      else row.copy(number=number,canonicalNumber=dialable(row.canonicalNumber)?:number)
    }.distinctBy{it.contactId to it.canonicalNumber}
      .sortedWith(compareByDescending<ContactDialOption>{normalized(it.name)==query}
        .thenBy{normalized(it.name)}.thenBy{it.contactId}.thenBy{it.type}.thenBy{it.number})
    if(candidates.size>MAX_CHOICES)return ContactDialResult.TooMany
    val first=candidates.firstOrNull()?:return ContactDialResult.NoMatch
    // A surname/first-name fragment or any additional plausible contact goes through selection.
    val accentsAgree=spelling(first.name)==spelling(name)||spelling(name)==query
    return if(candidates.size==1&&normalized(first.name)==query&&accentsAgree)ContactDialResult.Ready(first)
    else ContactDialResult.Choose(candidates)
  }
}

/** No network, no contact writes, and only the name-filtered small query. Results stay in UI memory. */
internal object LocalContactDial {
  fun lookup(context:Context,name:String):ContactDialResult{
    if(!ContactDialPolicy.validName(name))return ContactDialResult.NoMatch
    return try{
      val query=Phone.CONTENT_FILTER_URI.buildUpon().appendPath(Normalizer.normalize(name,Normalizer.Form.NFC))
        .appendQueryParameter(Phone.SEARCH_PHONE_NUMBER_KEY,"0")
        .appendQueryParameter(ContactsContract.DIRECTORY_PARAM_KEY,ContactsContract.Directory.DEFAULT.toString())
        .build()
      val projection=arrayOf(Phone.CONTACT_ID,Phone.DISPLAY_NAME_PRIMARY,Phone.NUMBER,Phone.NORMALIZED_NUMBER,Phone.TYPE,Phone.LABEL)
      context.contentResolver.query(query,projection,null,null,null)?.use{ cursor ->
        val rows=mutableListOf<ContactDialOption>()
        var count=0
        while(cursor.moveToNext()){
          if(++count>ContactDialPolicy.MAX_ROWS)return ContactDialResult.TooMany
          val display=cursor.getString(1)?.filterNot(Char::isISOControl)?.trim()?.take(160).orEmpty()
          val number=cursor.getString(2).orEmpty()
          if(display.isBlank()||number.isBlank())continue
          val type=Phone.getTypeLabel(context.resources,cursor.getInt(4),cursor.getString(5))
            .toString().filterNot(Char::isISOControl).take(40)
          rows+=ContactDialOption(cursor.getLong(0),display,number,type,cursor.getString(3)?:number)
        }
        ContactDialPolicy.resolve(name,rows)
      }?:ContactDialResult.Unavailable
    }catch(_:RuntimeException){ContactDialResult.Unavailable}
  }

  /** The user still presses the Call control. This app never dials from a contacts lookup. */
  fun dialerIntent(number:String):Intent?=ContactDialPolicy.dialable(number)?.let{
    Intent(Intent.ACTION_DIAL, Uri.fromParts("tel",it,null))
  }
}

package com.hyperosplus.app.ai

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small, bounded memory cache. Never stores raw source files or network content. */
internal object MimiThumbnailCache{
  private val cache=object:LruCache<String,ImageBitmap>(24*1024*1024){
    override fun sizeOf(key:String,value:ImageBitmap)=value.width*value.height*4
  }
  suspend fun load(key:String,decode:suspend()->ImageBitmap?):ImageBitmap?=withContext(Dispatchers.IO){
    cache.get(key)?:decode()?.also{cache.put(key,it)}
  }
  fun clear(){cache.evictAll()}
}

package com.hyperosplus.app.memory

/** Ephemeral inverted index over a decrypted snapshot; never write plaintext terms to disk.
 * Semantic queries still scan the vectors; lexical queries only score matching postings. */
internal class MemorySearchIndex(private val state:MemoryState){
  private val byId=state.entries.associateBy{it.id}
  private val terms=mutableMapOf<String,MutableSet<String>>()
  private val kinds=state.entries.groupBy{it.kind}
  init{
    for(e in state.entries){
      for(term in MemoryPolicy.words(e.topic+" "+e.text))terms.getOrPut(term){linkedSetOf()}.add(e.id)
    }
  }
  fun candidates(query:String,vector:String?):List<MemoryEntry>{
    if(vector!=null)return state.entries
    val ids=linkedSetOf<String>()
    for(term in MemoryPolicy.words(query.take(MemoryPolicy.MAX_INPUT)))terms[term]?.let{ids.addAll(it)}
    if(MemoryPolicy.taskQuery(query))for(kind in listOf(MemoryKind.TASK,MemoryKind.EPISODE))kinds[kind].orEmpty().forEach{ids.add(it.id)}
    if(MemoryPolicy.profileQuery(query))for(kind in listOf(MemoryKind.PERSONAL,MemoryKind.DEVICE))kinds[kind].orEmpty().forEach{ids.add(it.id)}
    return ids.mapNotNull{byId[it]}
  }
}

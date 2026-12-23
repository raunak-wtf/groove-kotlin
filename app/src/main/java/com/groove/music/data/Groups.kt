package com.groove.music.data

import kotlinx.serialization.Serializable

@Serializable internal data class GroupChange(val action:String, val id:String="", val content:String="", val options:List<String> = emptyList(), val choice:Int = -1)
@Serializable internal data class GroupRef(val id:String, val title:String="", val invited:Boolean=false)
@Serializable internal data class GroupMember(val id:String, val name:String, val username:String?, val role:String)
@Serializable internal data class GroupPost(
    val id:String, val sender:String, val name:String, val content:String, val createdAt:String,
    val announcement:Boolean, val options:List<String>?=null, val votes:List<Int>?=null, val choice:Int?=null
)
@Serializable internal data class GroupState(
    val title:String="", val members:List<GroupMember> = emptyList(),
    val messages:List<GroupPost> = emptyList(), val groups:List<GroupRef> = emptyList()
)

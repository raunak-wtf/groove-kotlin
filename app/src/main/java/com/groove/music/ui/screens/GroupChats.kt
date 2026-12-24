package com.groove.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.groove.music.data.*
import com.groove.music.ui.LocalGrooveContainer
import kotlinx.coroutines.*

@Composable
internal fun GroupChats(uid:String, exit:()->Unit) {
    var selected by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    key(selected) {
        GroupPage(uid,selected,{ selected=it },{ if(selected==null) exit() else selected=null })
    }
}

@Composable
private fun GroupPage(uid:String, id:String?, open:(String)->Unit, back:()->Unit) {
    val games = com.groove.music.ui.LocalGames.current
    val api=LocalGrooveContainer.current.api
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    var state by remember { mutableStateOf<GroupState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by rememberSaveable(id) { mutableStateOf("") }
    var sharingMusic by remember { mutableStateOf(false) }
    var members by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    val refresh = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val me=state?.members?.find { it.id==uid }
    val admin=me?.role in listOf("owner","admin")
    fun navigate() { if(members) members=false else back() }
    BackHandler { navigate() }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            api.watchChat(id,{ if(it==0) 5500L else 15000L }, refresh) {
                try {
                    state=api.groups(id)
                    if (dialog.isEmpty()) error=null
                    true
                } catch(e:CancellationException) { throw e }
                catch(e:Exception) {
                    if(e is ApiException && e.status in listOf(403,404)) state=null
                    error=e.message ?: "Unable to load groups"
                    false
                }
            }
        }
    }
    fun submit(action:String, content:String="", group:String=id.orEmpty(), options:List<String> = emptyList(), choice:Int = -1) {
        if(busy) return
        busy=true
        error=null
        scope.launch {
            try {
                val result=api.groupAction(GroupChange(action,group,content,options,choice))
                dialog=""
                when(action) {
                    "create","accept" -> open(result.id)
                    "leave" -> { members=false; back() }
                    "send","announce" -> draft=""
                }
                refresh.tryEmit(Unit)
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { error=e.message ?: "Please try again" }
            finally { busy=false }
        }
    }
    val data=state ?: GroupState()
    val list=rememberLazyListState()
    LaunchedEffect(data.messages.firstOrNull()?.id) {
        if(list.firstVisibleItemIndex<=1 || data.messages.firstOrNull()?.sender==uid) list.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal=12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={ navigate() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Back") }
            Text(if(id==null) "Groups" else data.title,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleLarge)
            if(id==null) TextButton({ dialog="create" }) { Text("+ New group") }
            else TextButton({ members=!members }) { Text(if(members) "Chat" else "${data.members.size} members") }
        }
        if(state==null || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { TextButton({ error=null; refresh.tryEmit(Unit) }) { Text("$it · Retry",color=MaterialTheme.colorScheme.error) } }
        if(id==null) {
            if(state!=null && data.groups.isEmpty()) Text("Create a private group and invite friends by @username.",Modifier.padding(16.dp))
            LazyColumn {
                items(data.groups,key={it.id}) { group ->
                    ListItem(headlineContent={ Text(group.title) }, supportingContent={ Text(if(group.invited) "Invitation · Members see chat history" else "Private group") },
                        trailingContent={
                            Row {
                                if(group.invited) TextButton({ submit("decline",group=group.id) }) { Text("Decline") }
                                Button({ if(group.invited) submit("accept",group=group.id) else open(group.id) }) { Text(if(group.invited) "Join" else "Open") }
                            }
                        })
                }
            }
        } else if(members) {
            if(admin) Button({ dialog="invite" }) { Text("Invite by username") }
            LazyColumn(Modifier.weight(1f)) {
                items(data.members,key={it.id}) { person ->
                    var menu by remember { mutableStateOf(false) }
                    ListItem(headlineContent={ Text(person.name) }, supportingContent={ Text("@${person.username.orEmpty()} · ${person.role}") },
                        trailingContent={
                            if(uid!=person.id) Box {
                                IconButton({menu=true}) { Icon(Icons.Rounded.MoreVert,"Member options") }
                                DropdownMenu(menu,{ menu=false }) {
                                    person.username?.let { handle ->
                                        DropdownMenuItem({ Text("Mention @$handle") },{ draft+=" @$handle "; members=false; menu=false })
                                    }
                                    val actions=when {
                                        me?.role=="owner" -> listOf(if(person.role=="admin") "demote" else "promote","transfer","remove")
                                        admin && person.role=="member" -> listOf("remove")
                                        else -> emptyList()
                                    }
                                    actions.forEach { action ->
                                        DropdownMenuItem({ Text(if(action=="transfer") "Transfer ownership" else action.replaceFirstChar { it.uppercase() }) },
                                            { target=person.id; dialog=action; menu=false })
                                    }
                                }
                            }
                        })
                }
            }
            if(me?.role!="owner" || data.members.size==1) TextButton({dialog="leave"}) { Text(if(me?.role=="owner") "Delete empty group" else "Leave group") }
        } else if(me!=null) {
            if(data.messages.isEmpty()) Text("Open Members to mention someone or manage invitations.")
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,reverseLayout=true,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items(data.messages,key={it.id}) { post ->
                    val mine=post.sender==uid
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine) Arrangement.End else Arrangement.Start) {
                        Surface(shape=MaterialTheme.shapes.large,color=if(mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.widthIn(max=310.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text((if(post.announcement) "Announcement · " else "")+post.name,style=MaterialTheme.typography.labelLarge)
                                val accent=MaterialTheme.colorScheme.primary
                                val invite = remember(post.content) { MusicInvite.parse(post.content) }
                                val game = remember(post.content) { GameLink.parse(post.content.trim()) }
                                if (game != null && post.options == null) {
                                    OutlinedButton({ games.show(game) }) {
                                        Icon(Icons.Rounded.SportsEsports, null)
                                        Text(" Join ${game.slug.replace('-', ' ')} · ${game.room}")
                                    }
                                } else if (invite != null && post.options == null) InviteCard(invite)
                                else Text(buildAnnotatedString {
                                    append(post.content)
                                    Regex("@[A-Za-z0-9_]+").findAll(post.content).forEach {
                                        addStyle(SpanStyle(background=accent.copy(alpha=.22f)),it.range.first,it.range.last+1)
                                    }
                                })
                                post.options?.forEachIndexed { index,label ->
                                    OutlinedButton({ submit("vote",post.id,choice=index) },enabled=!busy) {
                                        Text((if(post.choice==index) "✓ " else "")+label+" · "+(post.votes?.getOrNull(index) ?: 0))
                                    }
                                }
                                Text(remember(post.createdAt) { chatInstant(post.createdAt)?.atZone(java.time.ZoneId.systemDefault())?.format(java.time.format.DateTimeFormatter.ofPattern("d MMM · HH:mm")).orEmpty() },style=MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box {
                    var actions by remember { mutableStateOf(false) }
                    IconButton({ actions=true }, enabled = !busy) { Icon(Icons.Rounded.Add,"Games, music and polls") }
                    DropdownMenu(actions, { actions=false }) {
                        DropdownMenuItem({ Text("Start a game") }, {
                            actions = false
                            games.show(chat = com.groove.music.ui.GameTarget(id, data.title, group = true))
                        }, leadingIcon = { Icon(Icons.Rounded.SportsEsports, null) })
                        DropdownMenuItem({ Text("Jam or Blend") }, { actions=false; sharingMusic=true },
                            leadingIcon={ Icon(Icons.Rounded.QueueMusic,null) })
                        DropdownMenuItem({ Text("New poll") }, { actions=false; dialog="poll" },
                            leadingIcon={ Icon(Icons.Rounded.Poll,null) })
                    }
                }
                OutlinedTextField(draft,{draft=it.take(4000)},Modifier.weight(1f),placeholder={Text("Message")},enabled=!busy,maxLines=4)
                if(admin && draft.isNotBlank()) IconButton({dialog="announce"}) { Icon(Icons.Rounded.Campaign,"Post announcement") }
                IconButton({submit("send",draft)},enabled=!busy && draft.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send,"Send") }
            }
        }
    }
    if (sharingMusic && id != null && me != null) ChatMusicSheet({ sharingMusic = false }) { invite ->
        api.groupAction(GroupChange("send", id, invite))
        refresh.tryEmit(Unit)
    }
    if(dialog.isNotEmpty()) key(dialog) {
        var input by remember { mutableStateOf("") }
        var choices by remember { mutableStateOf("") }
        val field=when(dialog) { "create"->"Group name"; "invite"->"@username"; "poll"->"Question"; else->null }
        val title=when(dialog) {
            "create"->"New private group"; "invite"->"Invite a member"; "poll"->"New poll"
            "leave"->if(me?.role=="owner") "Delete this group and its history?" else "Leave this group?"; "announce"->"Post as announcement?"
            "transfer"->"Transfer ownership and give up control?"
            else -> dialog.replaceFirstChar { it.uppercase() }+" member?"
        }
        AlertDialog(onDismissRequest={if(!busy) dialog=""},title={Text(title)},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if(field!=null) OutlinedTextField(input,{input=it.take(80)},label={Text(field)},singleLine=true)
                if(dialog=="poll") OutlinedTextField(choices,{choices=it.take(1010)},label={Text("2–10 options, one per line")},minLines=3)
                if(dialog=="invite") Text("New members can see earlier messages.")
                if(dialog in listOf("remove","promote","demote","transfer")) Text(data.members.find { it.id==target }?.name.orEmpty())
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        },confirmButton={ TextButton({ submit(dialog,when { field!=null->input; dialog=="announce"->draft; else->target },options=choices.lines().filter { it.isNotBlank() }) },enabled=!busy && (field==null || input.isNotBlank())) { Text("Confirm") } },
            dismissButton={ TextButton({dialog="";error=null},enabled=!busy) {Text("Cancel")} })
    }
}

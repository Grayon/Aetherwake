package io.aetherwake.sky.content

import kotlinx.coroutines.launch
import com.pico.spatial.ui.platform.containers.closeStage
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import io.aetherwake.sky.AppLanguage
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GamePhase.*
import io.aetherwake.sky.R
import io.aetherwake.sky.pick
import kotlin.math.max
import kotlin.math.min

private val paper=Color(0xFFFFF5D9)
private val gold=Color(0xFFFFD28E)
private val ice=Color(0xFFAFF3FF)
private val red=Color(0xFFFFAE7D)
private val ink=Color(0xFF071326)
private val cardTop=Color(0xEB0B1D36)
private val cardMid=Color(0xE6071326)
private val cardBase=Color(0xDF050D1C)
private val gazeRim=Color(0xFFFFE2A8)
private val gazeText=Color(0xFFFFE6B3)
private val gazeDeep=Color(0xE6142846)
private val type=FontFamily(Font(R.font.serif))
private val brush=FontFamily(Font(R.font.brush))
private val shade=Shadow(Color(0xF0030C1A),Offset(0f,2f),8f)
// Elliptical ink wash. The centre retains contrast over bright cloud
// tops and ice. Both axes fade to zero before reaching a panel edge.
private fun Modifier.wash(strength:Float=.61f) = drawWithCache {
    val r=size.width*.5f
    val stretch=size.height/size.width.coerceAtLeast(1f)
    val brush=Brush.radialGradient(0f to ink.copy(strength),
        .56f to ink.copy(strength*.87f), .84f to ink.copy(strength*.22f),
        1f to Color.Transparent,center=Offset(r,size.height*.5f),radius=r.coerceAtLeast(1f))
    onDrawBehind {
        if(r>0f)scale(1f,stretch) { drawCircle(brush,r) }
    }
}
private fun Int.two()=toString().padStart(2,'0')
private fun clock(value:Float)=(value.toInt()/60).two()+":"+(value.toInt()%60).two()

@Composable
private fun Letter(label:String,size:Int=30,color:Color=paper,space:Int=2,
                   font:FontFamily=type,modifier:Modifier=Modifier) {
    Text(label,modifier=modifier,color=color,maxLines=1,softWrap=false,
        style=PicoTheme.typography.titleMedium.copy(fontSize=size.sp,lineHeight=(size*1.36f).sp,
            letterSpacing=space.sp,fontFamily=font,shadow=shade))
}

@Composable
private fun Gem(fill:Boolean=true,color:Color=gold,diameter:Int=12) {
    val box=Modifier.size(diameter.dp).rotate(45f)
    Box(if(fill)box.background(color) else box.border(1.dp,color))
}

// Keep shape/fill -> border -> spatialHoverEffect -> clickable order so PICO OS 6
// native eye-tracking hover conforms cleanly to each rounded capsule or card.
@Composable
private fun Choice(
    label:String,
    hero:Boolean=false,
    width:Int=269,
    height:Int=56,
    detail:String="",
    pill:Boolean=false,
    gazed:Boolean=false,
    lang:AppLanguage=AppLanguage.ZH,
    onClick:()->Unit
) {
    val tone=when {
        gazed -> gazeText
        hero -> gold
        else -> paper
    }
    val shape=if(pill)CircleShape else RoundedCornerShape(18.dp)
    val fill=when {
        gazed -> Brush.horizontalGradient(listOf(gold.copy(.38f),gazeDeep,gold.copy(.24f)))
        hero -> Brush.horizontalGradient(listOf(gold.copy(.22f),ink.copy(.58f),gold.copy(.09f)))
        else -> Brush.horizontalGradient(listOf(paper.copy(.075f),ink.copy(.48f)))
    }
    val borderWidth=if(gazed)2.dp else 1.dp
    val borderColor=when {
        gazed -> gazeRim
        hero -> gold.copy(.54f)
        else -> paper.copy(.16f)
    }
    val wide=width>=255 && !pill
    val centered=!wide && detail.isEmpty()
    val fontSize=if(lang.isZh) {
        when {
            height<=54 -> if(hero || gazed)28 else 27
            hero -> 31
            else -> 28
        }
    } else {
        when {
            width<=150 -> 20
            width<=196 -> 21
            width<=210 -> 22
            detail.isNotEmpty() && width>=500 -> 22
            height<=54 -> 22
            hero -> 25
            else -> 23
        }
    }
    val spacing=if(!lang.isZh)0 else if(wide)4 else 2
    val detailSize=if(lang.isZh)21 else 18
    Row(
        Modifier.size(width.dp,height.dp)
            .clip(shape)
            .background(fill,shape)
            .border(borderWidth,borderColor,shape)
            .spatialHoverEffect()
            .clickable(role=Role.Button,onClick=onClick)
            .padding(horizontal=if(!lang.isZh && width<=196)10.dp else if(centered)10.dp else 18.dp),
        horizontalArrangement=if(centered)Arrangement.Center else Arrangement.Start,
        verticalAlignment=Alignment.CenterVertically
    ) {
        if(wide) {
            Gem(hero || gazed,tone,if(hero || gazed)11 else 8)
            Spacer(Modifier.width(if(lang.isZh)14.dp else 12.dp))
        } else if(pill && (hero || gazed)) {
            Gem(true,gold,if(gazed)10 else 9)
            Spacer(Modifier.width(8.dp))
        }
        Letter(label,fontSize,tone,spacing)
        if(detail.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Letter(detail,detailSize,if(hero || gazed)gold.copy(alpha=.90f) else paper.copy(alpha=.82f),if(lang.isZh)1 else 0)
        }
    }
}

@Composable
private fun Rule(w:Int=548) {
    Box(Modifier.width(w.dp).height(1.dp)
        .background(Brush.horizontalGradient(listOf(gold.copy(alpha=.72f),gold.copy(alpha=.24f),Color.Transparent))))
}

private data class TitleAction(
    val label:String,
    val detail:String="",
    val hero:Boolean=false,
    val onClick:()->Unit
)

@Composable
private fun Logotype(lang:AppLanguage,size:Int=126) {
    if(lang.isZh) Letter("逐鲸",size,paper,(size*31/126).coerceAtLeast(22))
    else Letter("Aetherwake",(size*54/114).coerceAtLeast(46),paper,3)
}

@Composable
private fun MainChoices(s:FlightSession) {
    val lang=s.language
    val scope=rememberCoroutineScope()
    val saved=s.resumeAt?.takeIf { it!=GameChapter.NIGHT }
    val actions=if(saved!=null) listOf(
        TitleAction(lang.pick("继续航程","Continue"),if(lang.isZh)"·  ${saved.title(lang)}" else "· ${saved.title(lang)}",hero=true) { s.launch(false,saved) },
        TitleAction(lang.pick("从头开始","New Flight")) { s.launch(false,GameChapter.NIGHT) },
        TitleAction(lang.pick("章节选择","Chapters")) { s.page=Page.CHAPTERS },
        TitleAction(lang.pick("观看","Watch")) { s.launch(true,GameChapter.NIGHT) },
        TitleAction(lang.pick("操作说明","Controls")) { s.page=Page.SETTINGS },
        TitleAction(lang.pick("退出","Quit")) { scope.launch { closeStage() } }
    ) else listOf(
        TitleAction(lang.pick("开始","Start"),hero=true) { s.launch(false,GameChapter.NIGHT) },
        TitleAction(lang.pick("章节选择","Chapters")) { s.page=Page.CHAPTERS },
        TitleAction(lang.pick("观看","Watch")) { s.launch(true,GameChapter.NIGHT) },
        TitleAction(lang.pick("操作说明","Controls")) { s.page=Page.SETTINGS },
        TitleAction(lang.pick("退出","Quit")) { scope.launch { closeStage() } }
    )
    val compact=saved!=null
    val capsuleShape=RoundedCornerShape(50)
    val heroBrush=Brush.horizontalGradient(listOf(gold.copy(.24f),ink.copy(.72f),gold.copy(.15f)))
    val heroBorder=Brush.horizontalGradient(listOf(gold.copy(.68f),gold.copy(.32f)))
    Column(Modifier.width(412.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype(lang,if(compact)104 else 114)
        Spacer(Modifier.height(if(compact)20.dp else 26.dp))
        Column(
            verticalArrangement=Arrangement.spacedBy(if(compact)7.dp else 8.dp),
            horizontalAlignment=Alignment.CenterHorizontally
        ) {
            for(item in actions) {
                val rowHeight=if(item.hero) {
                    if(compact)58.dp else 64.dp
                } else {
                    if(compact)54.dp else 60.dp
                }
                val base=Modifier.size(348.dp,rowHeight).clip(capsuleShape)
                val styled=if(item.hero) {
                    base.background(heroBrush,capsuleShape).border(1.dp,heroBorder,capsuleShape)
                } else {
                    base.background(ink.copy(.56f),capsuleShape).border(1.dp,paper.copy(.18f),capsuleShape)
                }
                Row(
                    styled.spatialHoverEffect()
                        .clickable(role=Role.Button,onClick=item.onClick)
                        .padding(horizontal=20.dp),
                    horizontalArrangement=Arrangement.Center,
                    verticalAlignment=Alignment.CenterVertically
                ) {
                    if(item.hero) {
                        Gem(true,gold,10)
                        Spacer(Modifier.width(12.dp))
                    }
                    val fontSize=if(lang.isZh) {
                        if(item.hero)32 else if(compact)28 else 30
                    } else {
                        if(item.hero)25 else 24
                    }
                    val spacing=if(!lang.isZh)1 else if(item.detail.isNotEmpty())4 else if(item.label.length>2)6 else 16
                    Letter(item.label,fontSize,if(item.hero)gold else paper,spacing)
                    if(item.detail.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Letter(item.detail,if(lang.isZh)22 else 17,gold.copy(alpha=.88f),if(lang.isZh)1 else 0)
                    }
                }
            }
        }
    }
}



@Composable
private fun ChapterChoices(s:FlightSession) {
    val lang=s.language
    val onTitle=s.phase==TITLE
    val activeChapter=if(onTitle)(s.resumeAt ?: s.chosen) else s.status.chapter
    var second by remember(onTitle,s.resumeAt,s.status.chapter) {
        mutableStateOf((if(onTitle)(s.resumeAt ?: s.status.chapter) else s.status.chapter).start>=997f)
    }
    val list=GameChapter.entries.filter { (it.start>=997f)==second }
    val cardShape=RoundedCornerShape(16.dp)
    Letter(
        if(second)lang.pick("下篇   蚀日","Act II   Eclipse") else lang.pick("上篇   捕鲸舰队","Act I   Whaling Fleet"),
        if(lang.isZh)44 else 38,gold,if(lang.isZh)5 else 2
    )
    Spacer(Modifier.height(6.dp))
    Letter(
        if(onTitle)lang.pick("选择章节直接启程","Select a chapter to depart")
        else lang.pick("选择章节将从该章重新开始","Restarts from the selected chapter"),
        if(lang.isZh)23 else 21,paper.copy(alpha=.88f),if(lang.isZh)2 else 0
    )
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        for(row in list.chunked(2)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                for(c in row) {
                    val isSelected=c==activeChapter
                    val fill=if(isSelected)gold.copy(alpha=.16f) else paper.copy(alpha=.055f)
                    val rim=if(isSelected)gold.copy(alpha=.56f) else paper.copy(alpha=.15f)
                    Row(
                        Modifier.size(269.dp,60.dp)
                            .clip(cardShape)
                            .background(fill,cardShape)
                            .border(1.dp,rim,cardShape)
                            .semantics { selected=isSelected }
                            .spatialHoverEffect()
                            .clickable(role=Role.Button) { s.launch(if(onTitle)false else s.watching,c) }
                            .padding(horizontal=if(lang.isZh)18.dp else 14.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ) {
                        Gem(isSelected,if(isSelected)gold else paper.copy(.69f),9)
                        Spacer(Modifier.width(if(lang.isZh)14.dp else 10.dp))
                        Letter(c.title(lang),if(lang.isZh)30 else 22,if(isSelected)gold else paper,if(lang.isZh)4 else 0)
                        Spacer(Modifier.weight(1f))
                        Letter(clock(c.start),if(lang.isZh)21 else 19,if(isSelected)gold.copy(.9f) else paper.copy(.78f),0)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(GameChapter.entries.size>8) {
            Choice(
                if(second)lang.pick("查看上篇","View Act I") else lang.pick("查看下篇","View Act II"),
                true,269,56,pill=true,lang=lang
            ) { second=!second }
        }
        Choice(lang.pick("返回","Back"),width=184,height=56,pill=true,lang=lang) { s.page=Page.PORT }
    }
}

@Composable
private fun ClipChoices(s:FlightSession) {
    val lang=s.language
    var pilot by remember { mutableStateOf(!s.watching) }
    Letter(lang.pick("片段练习","Practice Clips"),if(lang.isZh)44 else 38,gold,if(lang.isZh)5 else 2)
    Spacer(Modifier.height(6.dp))
    Letter(lang.pick("结束当前航程，练习不改存档","Ends current flight; saves stay unchanged"),
        if(lang.isZh)23 else 20,paper.copy(alpha=.88f),if(lang.isZh)2 else 0)
    Spacer(Modifier.height(3.dp))
    Letter(
        if(pilot)lang.pick("手动驾驶 · 到点暂停","Pilot · Auto-pause at clip end")
        else lang.pick("观看演示 · 到点暂停","Watch · Auto-pause at clip end"),
        if(lang.isZh)22 else 20,ice,if(lang.isZh)2 else 0
    )
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        for(row in FlightClip.entries.chunked(2)) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for(clip in row) {
                    Choice(clip.label(lang),clip==s.currentClip,269,60,clock(clip.start.toFloat()),lang=lang) {
                        s.practice(clip,pilot)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Choice(
            if(pilot)lang.pick("切到观看","Watch Mode") else lang.pick("切到手动","Pilot Mode"),
            true,269,56,pill=true,lang=lang
        ) { pilot=!pilot }
        Choice(lang.pick("返回","Back"),width=184,height=56,pill=true,lang=lang) { s.page=Page.PORT }
    }
}

@Composable
private fun FireModeChoice(s:FlightSession) {
    val lang=s.language
    Choice(
        if(s.auto)lang.pick("射击：自动齐射","Fire: Auto-Salvo") else lang.pick("射击：手动锁定","Fire: Manual Lock"),
        hero=true,width=548,height=56,detail=lang.pick("点击切换","Toggle"),lang=lang
    ) { s.assist() }
}

@Composable
private fun Options(s:FlightSession,requestTrackingPermissions:()->Unit) {
    val lang=s.language
    val tipSize=if(lang.isZh)21 else 18
    Letter(lang.pick("操作与设置","Controls & Settings"),if(lang.isZh)42 else 36,gold,if(lang.isZh)5 else 2)
    Spacer(Modifier.height(8.dp))
    Rule()
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Letter(lang.pick("眼动瞄准 · 默认自动齐射，驾驶时可随时切换手动","Eye Aim · Defaults to Auto-Salvo; toggle anytime"),tipSize,gold,0)
        Letter(lang.pick("自动 · 扫过标记即可，无须按住，按 X 切换模式","Auto · Sweep markers to fire; press X to switch"),tipSize,paper,0)
        Letter(lang.pick("手动 · 单手捏住或按住任一扳机，扫锁后松开齐射","Manual · Pinch or hold trigger, sweep, then release"),tipSize,paper,0)
        Letter(lang.pick("连锁技巧 · 扫多机或原地盯住重甲，最多叠满八锁","Chains · Sweep wings or dwell on armor up to 8 locks"),tipSize,paper,0)
        Letter(lang.pick("暂停 · 按 A 或低头停留后选暂停，坐站自动齐眼高","Pause · Press A or glance down; eye height auto-aligns"),tipSize,ice,0)
    }
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(10.dp))
    val eyeDetail=when {
        !s.eyeAim -> lang.pick("当前头控","Head Aim")
        !s.eyePermGranted -> lang.pick("点击授权","Grant Access")
        s.eyeTrackingLive -> lang.pick("眼追生效中","Active")
        else -> lang.pick("等待眼动","Waiting")
    }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        FireModeChoice(s)
        Choice(
            if(s.eyeAim && !s.eyePermGranted)lang.pick("授权眼手追踪","Allow Eye & Hand Tracking")
            else if(s.eyeAim)lang.pick("关闭眼动瞄准","Disable Eye Aim")
            else lang.pick("开启眼动瞄准","Enable Eye Aim"),
            true,548,56,detail=eyeDetail,lang=lang
        ) {
            if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
            else {
                s.toggleEyeAim()
                if(s.eyeAim && (!s.eyePermGranted || !s.handPermGranted)) requestTrackingPermissions()
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Choice(if(s.muted)lang.pick("开启声音","Unmute") else lang.pick("静音","Mute"),width=269,height=56,lang=lang,onClick=s::sound)
            Choice(lang.pick("回正视角","Recenter View"),width=269,height=56,lang=lang,onClick=s::center)
        }
        Row(
            Modifier.width(548.dp),
            horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically
        ) {
            Choice(lang.pick("返回","Back"),width=204,height=54,pill=true,lang=lang) { s.page=Page.PORT }
            if(s.best>0)Letter(lang.pick("全程最高分   ${s.best}","Best Run   ${s.best}"),if(lang.isZh)23 else 20,gold,if(lang.isZh)1 else 0)
        }
    }
}

@Composable
private fun Report(st:Status,lang:AppLanguage) {
    if(!st.fought) {
        Column {
            if(st.songs>0) Letter(lang.pick("鲸歌回应    ${st.replies} / ${st.songs}","Songs Answered    ${st.replies} / ${st.songs}"),
                if(lang.isZh)36 else 30,gold,if(lang.isZh)3 else 1)
            Letter(lang.pick("得分    ${st.score}","Score    ${st.score}"),if(lang.isZh)27 else 24,paper,if(lang.isZh)2 else 1)
        }
        return
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Letter(st.grade,112,gold,1)
        Spacer(Modifier.width(28.dp))
        Column {
            Letter(lang.pick("击落   ${st.rate}%      受击   ${st.hits}","Kills   ${st.rate}%      Hits   ${st.hits}"),
                if(lang.isZh)26 else 23,space=if(lang.isZh)1 else 0)
            Letter(lang.pick("最高锁定   ${st.bestChain}     得分   ${st.score}","Max Lock   ${st.bestChain}     Score   ${st.score}"),
                if(lang.isZh)26 else 23,space=if(lang.isZh)1 else 0)
        }
    }
}

@Composable
private fun InPort(s:FlightSession,openSpecimen:()->Unit) {
    val lang=s.language
    val st=s.status
    val finished=s.phase==WON
    val name=when(s.phase) {
        WON -> lang.pick("鲸归星海","Return to the Stars")
        LOST -> st.objective
        else -> lang.pick("暂停飞行","Paused")
    }
    Letter(name,if(lang.isZh)50 else if(name.length>22)30 else 40,paper,if(lang.isZh)5 else 1)
    Spacer(Modifier.height(8.dp))
    Letter(st.chapter.title(lang)+"    "+clock(st.time)+"   /   "+clock(Game.DURATION),if(lang.isZh)26 else 23,gold,if(lang.isZh)2 else 0)
    Spacer(Modifier.height(6.dp))
    val clip=s.currentClip
    if(clip!=null) {
        val mode=if(s.watching)lang.pick("观看","Watch") else lang.pick("手动","Pilot")
        val sec=clip.end-clip.start
        Letter(if(lang.isZh)"${clip.label(lang)}练习   $mode   $sec 秒" else "${clip.label(lang)}   $mode   ${sec}s",
            if(lang.isZh)22 else 20,ice,if(lang.isZh)2 else 0)
        Spacer(Modifier.height(4.dp))
    } else if(s.watching) {
        Letter(lang.pick("观赏航程","Watch Mode"),if(lang.isZh)22 else 20,ice,if(lang.isZh)2 else 0)
        Spacer(Modifier.height(4.dp))
    }
    if(!s.paused)Report(st,lang)
    else Letter(lang.pick("得分   ${st.score}     连击   ${st.combo}","Score   ${st.score}     Combo   ${st.combo}"),
        if(lang.isZh)26 else 23,space=if(lang.isZh)2 else 0)
    Spacer(Modifier.height(10.dp))
    Rule()
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(s.paused) {
            if(clip!=null) {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Choice(lang.pick("再练本段","Replay Clip"),true,269,54,lang=lang) { s.practice(clip,!s.watching) }
                    Choice(lang.pick("继续飞行","Resume"),width=269,height=54,lang=lang,onClick=s::pause)
                }
            } else if(s.watching) {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Choice(lang.pick("继续飞行","Resume"),true,269,54,lang=lang,onClick=s::pause)
                    Choice(lang.pick("接管飞龙","Take Control"),width=269,height=54,lang=lang,onClick=s::takeOver)
                }
            } else {
                Choice(lang.pick("继续飞行","Resume"),true,548,56,lang=lang,onClick=s::pause)
            }
            FireModeChoice(s)
            val navCount=(if(clip==null)1 else 0)+(if(s.canPractice)1 else 0)+1
            val navWidth=when(navCount) {
                3 -> 176
                2 -> 269
                else -> 548
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                if(clip==null)Choice(lang.pick("章节选择","Chapters"),width=navWidth,height=54,lang=lang) { s.page=Page.CHAPTERS }
                if(s.canPractice)Choice(lang.pick("片段练习","Clips"),width=navWidth,height=54,lang=lang) { s.page=Page.CLIPS }
                Choice(lang.pick("生灵图鉴","Bestiary"),width=navWidth,height=54,lang=lang,onClick=openSpecimen)
            }
            val saved=s.resumeAt
            if(clip==null && saved!=null && saved!=st.chapter) {
                Choice(lang.pick("继续航程","Continue"),width=548,height=54,detail=saved.title(lang),lang=lang) { s.launch(false,saved) }
            }
        } else if(clip!=null) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Choice(lang.pick("再练本段","Replay Clip"),true,269,56,lang=lang) { s.practice(clip,!s.watching) }
                Choice(lang.pick("片段练习","Practice Clips"),width=269,height=56,lang=lang) { s.page=Page.CLIPS }
            }
        } else if(s.canRetry) {
            Choice(lang.pick("从本关重试","Retry Chapter"),true,548,56,lang=lang,onClick=s::retry)
        } else if(finished) {
            Choice(lang.pick("再次启程","Fly Again"),true,548,56,lang=lang) { s.launch(false,GameChapter.NIGHT) }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Choice(lang.pick("操作与设置","Settings"),width=269,height=54,lang=lang) { s.page=Page.SETTINGS }
            Choice(lang.pick("主菜单","Main Menu"),width=269,height=54,lang=lang,onClick=s::home)
        }
    }
}

@Composable
internal fun FlightError(lang:AppLanguage=AppLanguage.ZH,exit:()->Unit) {
    Column(Modifier.fillMaxSize().wash(.9f),verticalArrangement=Arrangement.Center,
        horizontalAlignment=Alignment.CenterHorizontally) {
        Logotype(lang,110)
        Letter(lang.pick("场景加载失败，请重新打开应用","Scene failed to load. Please reopen."),
            if(lang.isZh)26 else 22,gold,if(lang.isZh)2 else 0)
        Spacer(Modifier.height(18.dp))
        Choice(lang.pick("退出","Quit"),hero=true,width=184,height=58,pill=true,lang=lang,onClick=exit)
    }
}

@Composable
internal fun Hangar(s:FlightSession,openSpecimen:()->Unit,requestTrackingPermissions:()->Unit={}) {
    // Keep the hidden pause panel out of the flight HUD's state reads.
    if(s.flying && !s.paused)return
    val lang=s.language
    val ready=s.ready && s.tracking
    val dark=s.paused || s.phase!=TITLE || s.page!=Page.PORT || (ready && s.preparing)
    if(!dark) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterStart) {
            Column(Modifier.padding(start=52.dp)) {
                if(!ready) {
                    // Reserve the menu height to avoid a title jump at readiness.
                    Column(Modifier.width(412.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Logotype(lang,114)
                        Spacer(Modifier.height(54.dp))
                        Box(Modifier.fillMaxWidth().height(258.dp),contentAlignment=Alignment.TopCenter) {
                            Letter(
                                if(!s.ready)lang.pick("正在唤醒云鲸…","Waking the Sky Whale…")
                                else lang.pick("等待头显恢复追踪…","Waiting for headset tracking…"),
                                if(lang.isZh)27 else 22,gold,if(lang.isZh)2 else 0,modifier=Modifier.padding(top=23.dp)
                            )
                        }
                    }
                } else {
                    MainChoices(s)
                }
            }
        }
        return
    }
    val cardShape=RoundedCornerShape(30.dp)
    val cardBrush=Brush.verticalGradient(listOf(cardTop,cardMid,cardBase))
    Box(Modifier.fillMaxSize().padding(horizontal=16.dp,vertical=10.dp),contentAlignment=Alignment.CenterStart) {
        Column(
            Modifier.fillMaxWidth()
                .clip(cardShape)
                .background(cardBrush,cardShape)
                .border(1.dp,gold.copy(alpha=.30f),cardShape)
                .padding(horizontal=30.dp,vertical=22.dp)
        ) {
            when {
                !ready -> Box(Modifier.fillMaxWidth().height(180.dp),contentAlignment=Alignment.Center) {
                    Letter(
                        if(!s.ready)lang.pick("正在唤醒云鲸…","Waking the Sky Whale…")
                        else lang.pick("等待头显恢复追踪…","Waiting for headset tracking…"),
                        if(lang.isZh)27 else 22,gold,if(lang.isZh)2 else 0
                    )
                }
                s.preparing -> Box(Modifier.fillMaxWidth().height(160.dp),contentAlignment=Alignment.CenterStart) {
                    Letter(lang.pick("准备片段…","Preparing clip…"),if(lang.isZh)34 else 28,gold,if(lang.isZh)2 else 0)
                }
                s.page==Page.CLIPS && s.canPractice -> ClipChoices(s)
                s.page==Page.CHAPTERS -> ChapterChoices(s)
                s.page==Page.SETTINGS -> Options(s,requestTrackingPermissions)
                else -> InPort(s,openSpecimen)
            }
        }
    }
}

@Composable
private fun Health(hp:Int,tone:Color) {
    Row(horizontalArrangement=Arrangement.spacedBy(13.dp),verticalAlignment=Alignment.CenterVertically) {
        repeat(5){ Gem(it<hp,tone,14) }
    }
}

private fun dissolve(t:Float,a:Float,b:Float)=
    min(smoothStep(a,a+1.05f,t),smoothStep(b,b-1.25f,t))

@Composable
private fun BoxScope.Intertitle(st:InstrumentView,lang:AppLanguage) {
    val t=st.time
    val chapterAge=t-st.chapter.start
    if(chapterAge in 0f..5.6f && t>10f) {
        Row(
            Modifier.align(Alignment.TopStart).padding(top=38.dp,start=11.dp)
                .alpha(dissolve(chapterAge,0f,5.6f)).wash().padding(horizontal=66.dp,vertical=26.dp),
            verticalAlignment=Alignment.CenterVertically
        ) {
            Letter((st.chapter.ordinal+1).two(),28,gold,2)
            Spacer(Modifier.width(20.dp))
            Letter(st.chapter.title(lang),if(lang.isZh)51 else 44,paper,if(lang.isZh)6 else 2,if(lang.isZh)brush else type)
        }
    }
}

// Track both hover gaze (before pinch) and press/drag/release on the transparent
// instrument plane. When live EyeTrackingProvider is active, SweepAim keeps eye
// aiming in control during a pinch instead of letting indirect panel drag hijack it.
private fun Modifier.sweepTargets(aim:SweepAim) = pointerInput(aim) {
    try {
        awaitPointerEventScope {
            var activeId:PointerId?=null
            while(true) {
                val event=awaitPointerEvent()
                if(size.width<1 || size.height<1)continue
                val changes=event.changes
                if(activeId==null) {
                    val down=changes.firstOrNull { it.pressed && !it.isConsumed }
                    if(down!=null) {
                        activeId=down.id
                        aim.press(down.position.x/size.width,down.position.y/size.height)
                        down.consume()
                    } else if(event.type==PointerEventType.Exit) {
                        aim.leaveHover()
                    } else {
                        val hover=changes.firstOrNull { !it.isConsumed }
                        if(hover!=null) aim.hover(hover.position.x/size.width,hover.position.y/size.height)
                    }
                } else {
                    val change=changes.firstOrNull { it.id==activeId }
                    if(change==null || change.isConsumed) {
                        activeId=null
                        aim.reset()
                    } else if(!change.pressed) {
                        activeId=null
                        aim.release()
                        change.consume()
                    } else {
                        if(change.position!=change.previousPosition)
                            aim.move(change.position.x/size.width,change.position.y/size.height)
                        change.consume()
                    }
                }
            }
        }
    } finally {
        aim.reset()
    }
}

@Composable
internal fun Instruments(s:FlightSession) {
    val context=LocalContext.current.applicationContext
    if(remember(context) { CaptureFlags.refresh(context) }.hideHud)return
    val view by remember(s) {
        derivedStateOf(structuralEqualityPolicy()) { instrumentView(s.flying,s.paused) { s.status } }
    }
    val st=view ?: return
    val lang=s.language
    val tone=if(st.danger || st.hurt)red else paper
    val field=Modifier.fillMaxSize()
    val canFire=!s.watching && !st.cinematic && !st.report
    Box(if(canFire)field.sweepTargets(s.world.sweep) else field) {
        if(!st.cinematic && !st.report) {
            if(st.objective.isNotEmpty() || st.boss>=0) {
                Column(Modifier.align(Alignment.TopCenter).padding(top=22.dp)
                    .wash(if(st.danger || st.hurt) .82f else .71f)
                    .padding(horizontal=131.dp,vertical=31.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    if(st.objective.isNotEmpty())Letter(st.objective,if(lang.isZh)29 else 24,tone,if(lang.isZh)2 else 0)
                    if(st.boss>=0) {
                        Spacer(Modifier.height(9.dp))
                        Box(Modifier.width(418.dp).height(5.dp).background(ink.copy(.7f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(st.boss.coerceIn(0f,1f)).background(gold))
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start=12.dp,bottom=19.dp)
                .wash(.59f).padding(horizontal=53.dp,vertical=24.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(26.dp)) {
                Health(st.hp,if(st.hp<=2 || st.hurt)red else gold)
                if(st.escort>=0) { Letter(lang.pick("鲸犊","Calf"),23,ice,if(lang.isZh)2 else 1);Health(st.escort,ice) }
            }
            if(st.locks>0 || st.score>0 || st.assisted)Column(Modifier.align(Alignment.BottomEnd).padding(end=9.dp,bottom=8.dp)
                .wash().padding(horizontal=56.dp,vertical=28.dp),
                horizontalAlignment=Alignment.End) {
                if(st.assisted)Letter(lang.pick("自动齐射","AUTO-SALVO"),if(lang.isZh)19 else 16,gold.copy(alpha=.88f),if(lang.isZh)2 else 1)
                if(st.locks>0)Letter(lang.pick("锁定    ${st.locks} / 8","LOCK    ${st.locks} / 8"),if(lang.isZh)27 else 24,gold,if(lang.isZh)2 else 1)
                if(st.score>0)Letter(st.score.toString().padStart(6,'0')+(if(st.combo>=2)"   ×${st.combo}" else ""),27,paper)
            }
        }
        Intertitle(st,lang)
    }
}

@Composable
private fun GazeCursor(u:Float,v:Float) {
    val haloSize=22f
    val x=(u*DeckBar.WIDTH_DP-haloSize*.5f).coerceIn(0f,DeckBar.WIDTH_DP-haloSize)
    val y=(v*DeckBar.HEIGHT_DP-haloSize*.5f).coerceIn(0f,DeckBar.HEIGHT_DP-haloSize)
    Box(
        Modifier.offset(x.dp,y.dp)
            .size(22.dp)
            .clearAndSetSemantics {}
            .clip(CircleShape)
            .background(gold.copy(alpha=.26f),CircleShape),
        contentAlignment=Alignment.Center
    ) {
        Box(
            Modifier.size(8.dp)
                .clip(CircleShape)
                .background(paper.copy(alpha=.94f),CircleShape)
                .border(1.dp,gold,CircleShape)
        )
    }
}

@Composable
internal fun Controls(s:FlightSession) {
    val context=LocalContext.current.applicationContext
    if(remember(context) { CaptureFlags.refresh(context) }.hideHud)return
    if(!s.flying || s.paused)return
    val lang=s.language
    if(!s.controlsOpen) {
        // The collapsed pill accepts a direct Compose ray click only.
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Row(
                Modifier.size(96.dp,48.dp)
                    .clip(CircleShape)
                    .background(ink.copy(.56f),CircleShape)
                    .border(1.dp,paper.copy(.22f),CircleShape)
                    .semantics { contentDescription=lang.pick("暂停","Pause") }
                    .spatialHoverEffect()
                    .clickable(role=Role.Button) { s.activateDeckSlot(0) },
                horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
                verticalAlignment=Alignment.CenterVertically
            ) {
                repeat(2) { Box(Modifier.size(4.dp,18.dp).clip(CircleShape).background(paper.copy(.64f),CircleShape)) }
            }
        }
        return
    }
    val hovered=s.deckHoveredSlot
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Row(
                Modifier.height(78.dp)
                    .clip(CircleShape)
                    .background(ink.copy(.88f),CircleShape)
                    .border(1.dp,gold.copy(.32f),CircleShape)
                    .padding(horizontal=16.dp),
                horizontalArrangement=Arrangement.spacedBy(DeckBar.SLOT_GAP_DP.dp,Alignment.CenterHorizontally),
                verticalAlignment=Alignment.CenterVertically
            ) {
                Choice(lang.pick("暂停","Pause"),width=DeckBar.SLOT_PAUSE_W,height=54,pill=true,gazed=hovered==0,lang=lang) {
                    s.activateDeckSlot(0)
                }
                if(s.watching) {
                    Choice(lang.pick("接管飞龙","Take Control"),true,DeckBar.SLOT_MODE_W,54,pill=true,gazed=hovered==1,lang=lang) {
                        s.activateDeckSlot(1)
                    }
                } else {
                    Choice(if(s.auto)lang.pick("切换手动","Manual Lock") else lang.pick("自动齐射","Auto-Salvo"),
                        width=DeckBar.SLOT_MODE_W,height=54,pill=true,gazed=hovered==1,lang=lang) {
                        s.activateDeckSlot(1)
                    }
                }
                Choice(lang.pick("回正","Recenter"),width=DeckBar.SLOT_CENTER_W,height=54,pill=true,gazed=hovered==2,lang=lang) {
                    s.activateDeckSlot(2)
                }
                Choice(lang.pick("主菜单","Menu"),width=DeckBar.SLOT_HOME_W,height=54,pill=true,gazed=hovered==3,lang=lang) {
                    s.activateDeckSlot(3)
                }
            }
        }
        if(s.deckGazeVisible)GazeCursor(s.deckGazeU,s.deckGazeV)
    }
}

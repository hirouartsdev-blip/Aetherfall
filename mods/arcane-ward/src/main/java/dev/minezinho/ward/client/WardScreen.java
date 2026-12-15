package dev.minezinho.ward.client;

import dev.minezinho.ward.WardNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Compact server-authoritative controls; only managers receive the private access list. */
public final class WardScreen extends Screen {
    private WardNetwork.View view;
    private EditBox radius,name;
    private Button activation,preview,barrierTab,playersTabButton;
    private int x,y,w,h,ticks,viewAtTicks,page,rows;
    private boolean playersTab;
    private final List<AbstractWidget> barrierWidgets=new ArrayList<>(),accessWidgets=new ArrayList<>();
    private final List<Button> entries=new ArrayList<>();
    public WardScreen(WardNetwork.View view){super(Component.translatable("ui.arcane_ward.title"));this.view=view;}
    public BlockPos pos(){return view.pos();}
    public void update(WardNetwork.View p){
        boolean changedAccess=view.editable()!=p.editable();view=p;viewAtTicks=ticks;
        if(changedAccess){rebuildWidgets();return;}
        if(radius!=null&&!radius.isFocused())radius.setValue(Integer.toString((int)p.radius()));
        if(activation!=null){activation.setMessage(activationLabel());activation.active=p.editable();}
        if(playersTabButton!=null)playersTabButton.setMessage(Component.translatable("ui.arcane_ward.tab_players",p.allowed().size()));
        rebuildEntries();
    }
    @Override protected void init(){
        entries.clear();barrierWidgets.clear();accessWidgets.clear();activation=null;preview=null;barrierTab=null;playersTabButton=null;name=null;
        w=Math.min(354,width-12);h=Math.min(view.editable()?284:220,height-12);x=(width-w)/2;y=(height-h)/2;
        rows=Math.max(1,Math.min(5,(h-197)/18));
        if(view.editable()){
            int tabWidth=(w-30)/2;
            barrierTab=Button.builder(Component.translatable("ui.arcane_ward.tab_barrier"),b->tab(false))
                .bounds(x+12,y+97,tabWidth,18).build();addRenderableWidget(barrierTab);
            playersTabButton=Button.builder(Component.translatable("ui.arcane_ward.tab_players",view.allowed().size()),b->tab(true))
                .bounds(x+w-tabWidth-12,y+97,tabWidth,18).build();addRenderableWidget(playersTabButton);
        }
        int radiusY=view.editable()?121:99;
        radius=new EditBox(font,x+105,y+radiusY,65,18,Component.translatable("ui.arcane_ward.radius"));
        radius.setMaxLength(4);radius.setValue(Integer.toString((int)view.radius()));
        radius.setFilter(s->s.isEmpty()||s.matches("[0-9]{1,4}"));radius.setEditable(view.editable());
        addRenderableWidget(radius);barrierWidgets.add(radius);
        var apply=Button.builder(Component.translatable("ui.arcane_ward.apply"),b->send(2,radius.getValue()))
            .bounds(x+178,y+radiusY,72,18).build();apply.active=view.editable();
        addRenderableWidget(apply);barrierWidgets.add(apply);
        preview=Button.builder(Component.translatable("ui.arcane_ward.preview"),b->{send(8,"");b.active=false;})
            .bounds(x+12,y+(view.editable()?171:125),w-24,20).build();
        preview.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.preview_hint")));
        preview.active=!WardVisuals.hasPreview();addRenderableWidget(preview);barrierWidgets.add(preview);
        if(view.editable()){
            activation=Button.builder(activationLabel(),b->{send(5,Boolean.toString(!view.enabled()));b.active=false;})
                .bounds(x+12,y+145,w-24,20).build();
            activation.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.aircraft_hint")));
            addRenderableWidget(activation);barrierWidgets.add(activation);
            name=new EditBox(font,x+12,y+123,w-24,18,Component.translatable("ui.arcane_ward.player_name"));
            name.setMaxLength(16);name.setHint(Component.translatable("ui.arcane_ward.player_name"));addRenderableWidget(name);accessWidgets.add(name);
            int buttonWidth=(w-30)/2;
            var access=Button.builder(Component.translatable("ui.arcane_ward.add_access"),b->addPlayer(3))
                .bounds(x+12,y+148,buttonWidth,18).build();addRenderableWidget(access);accessWidgets.add(access);
            var admin=Button.builder(Component.translatable("ui.arcane_ward.add_admin"),b->addPlayer(6))
                .bounds(x+w-buttonWidth-12,y+148,buttonWidth,18).build();addRenderableWidget(admin);accessWidgets.add(admin);
            var prev=Button.builder(Component.literal("‹"),b->{if(page>0){page--;rebuildEntries();}})
                .bounds(x+12,y+h-25,20,17).build();addRenderableWidget(prev);accessWidgets.add(prev);
            var next=Button.builder(Component.literal("›"),b->{if((page+1)*rows<view.allowed().size()){page++;rebuildEntries();}})
                .bounds(x+36,y+h-25,20,17).build();addRenderableWidget(next);accessWidgets.add(next);
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose())
            .bounds(x+w-82,y+h-25,70,17).build());
        rebuildEntries();tab(playersTab);
    }
    private void addPlayer(int action){
        if(name!=null&&!name.getValue().isBlank()){send(action,name.getValue().trim());name.setValue("");}
    }
    private void tab(boolean players){
        playersTab=view.editable()&&players;
        for(var widget:barrierWidgets)widget.visible=!playersTab;
        for(var widget:accessWidgets)widget.visible=playersTab;
        for(var widget:entries)widget.visible=playersTab;
        if(barrierTab!=null){barrierTab.active=playersTab;playersTabButton.active=!playersTab;}
    }
    private void rebuildEntries(){
        for(Button b:entries)removeWidget(b);entries.clear();if(!view.editable()||minecraft==null||font==null)return;
        page=Math.min(page,Math.max(0,(view.allowed().size()-1)/Math.max(1,rows)));
        int end=Math.min(view.allowed().size(),(page+1)*rows);
        for(int i=page*rows;i<end;i++){
            var entry=view.allowed().get(i);int line=i-page*rows;
            Button role=Button.builder(Component.translatable(entry.manager()?"ui.arcane_ward.role_admin":"ui.arcane_ward.grant_admin"),
                ignored->send(entry.manager()?7:6,entry.manager()?entry.id().toString():entry.name()))
                .bounds(x+w-120,y+176+line*18,83,16).build();
            role.setTooltip(Tooltip.create(Component.translatable(entry.manager()?"ui.arcane_ward.demote_admin":"ui.arcane_ward.promote_admin")));
            role.visible=playersTab;entries.add(role);addRenderableWidget(role);
            Button remove=Button.builder(Component.literal("×"),ignored->send(4,entry.id().toString()))
                .bounds(x+w-33,y+176+line*18,20,16).build();
            remove.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.remove_player")));
            remove.visible=playersTab;entries.add(remove);addRenderableWidget(remove);
        }
    }
    private void send(int action,String value){PacketDistributor.sendToServer(new WardNetwork.Action(view.pos(),action,value));}
    private Component activationLabel(){return Component.translatable(view.enabled()?"ui.arcane_ward.disable":"ui.arcane_ward.enable");}
    @Override public void tick(){
        super.tick();if(++ticks%40==0)send(0,"");
        if(preview!=null)preview.active=!WardVisuals.hasPreview();
        if(minecraft==null||minecraft.player==null||minecraft.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(view.pos()))>10*10)onClose();
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        g.fill(0,0,width,height,0x90070610);g.fill(x,y,x+w,y+h,0xF0191428);
        g.fill(x,y,x+w,y+2,0xFF91C4FA);g.fill(x,y+h-1,x+w,y+h,0xFF587DA7);
        g.drawString(font,title,x+12,y+11,0xE7D4FF,false);
        g.drawString(font,Component.translatable("ui.arcane_ward.owner",view.ownerName()),x+12,y+26,0xA69AB8,false);
        double ratio=view.capacity()>0?Math.clamp(view.mana()/view.capacity(),0,1):0;
        int bar=x+12,barWidth=w-24;
        g.fill(bar,y+40,bar+barWidth,y+52,0xFF342C42);
        g.fill(bar,y+40,bar+(int)(barWidth*ratio),y+52,view.mana()>0?0xFF529CDE:0xFF69616E);
        g.drawCenteredString(font,Component.literal(String.format(Locale.ROOT,"%.1f%%",ratio*100)),x+w/2,y+42,0xFFFFFF);
        g.drawString(font,Component.translatable("ui.arcane_ward.mana",number(view.mana()),number(view.capacity())),x+12,y+58,0xDCCBEA,false);
        double seconds=Math.max(0,view.remainingSeconds()-(view.active()?(ticks-viewAtTicks)/20.0:0));
        String state=!view.enabled()?"ui.arcane_ward.paused":view.active()?"ui.arcane_ward.remaining":"ui.arcane_ward.inactive";
        g.drawString(font,Component.translatable(state,duration(seconds)),x+12,y+71,!view.enabled()?0xE6BE82:view.active()?0xBAE6D0:0xF1ADA9,false);
        if(!view.enabled())g.drawString(font,Component.translatable("ui.arcane_ward.potential",duration(seconds)),x+12,y+84,0xBFA783,false);
        if(playersTab){
            if(view.allowed().isEmpty())g.drawString(font,Component.translatable("ui.arcane_ward.empty"),x+12,y+180,0x9587A4,false);
            else for(int i=page*rows;i<Math.min(view.allowed().size(),(page+1)*rows);i++){
                var entry=view.allowed().get(i);int rowY=y+180+(i-page*rows)*18;
                g.drawString(font,font.plainSubstrByWidth(entry.name(),w-144),x+12,rowY,entry.manager()?0xBFE3FF:0xDCCBEA,false);
            }
            g.drawString(font,Component.literal((page+1)+" / "+Math.max(1,(view.allowed().size()+rows-1)/rows)),x+63,y+h-20,0xA69AB8,false);
        }else{
            int radiusY=view.editable()?126:104;
            g.drawString(font,Component.translatable("ui.arcane_ward.radius"),x+12,y+radiusY,0xDCCBEA,false);
            g.drawString(font,Component.translatable("ui.arcane_ward.blocks"),x+258,y+radiusY,0xA69AB8,false);
            if(view.editable()){
                if(h>=248)g.drawWordWrap(font,Component.translatable("ui.arcane_ward.aircraft_hint"),x+12,y+200,w-24,0xAFB5C0);
                if(h>=276)g.drawWordWrap(font,Component.translatable("ui.arcane_ward.channel_hint"),x+12,y+228,w-24,0xA4C5E8);
            }else{
                g.drawWordWrap(font,Component.translatable("ui.arcane_ward.owner_only"),x+12,y+151,w-24,0xA69AB8);
                if(h>=220)g.drawWordWrap(font,Component.translatable("ui.arcane_ward.channel_hint"),x+12,y+173,w-24,0xA4C5E8);
            }
        }
        super.render(g,mouseX,mouseY,partial);
    }
    private static String number(double v){return String.format(Locale.ROOT,"%.1f",v);}
    private static String duration(double seconds){long mins=(long)(seconds/60);return mins/60+"h "+mins%60+"min";}
    @Override public boolean isPauseScreen(){return false;}
}

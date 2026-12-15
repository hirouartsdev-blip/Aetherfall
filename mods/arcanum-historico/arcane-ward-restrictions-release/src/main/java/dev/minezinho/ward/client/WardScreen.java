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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Crisp information on the left; all controls stay in a scrollable right-hand column. */
public final class WardScreen extends Screen {
    private static final String[] DIRECTIONS={"east","west","up","down","south","north"};
    private WardNetwork.View view;
    private final EditBox[] extents=new EditBox[6];
    private final List<Control> controls=new ArrayList<>();
    private record Control(AbstractWidget widget,int offset){}
    private EditBox name;
    private Button activation,preview,barrierTab,playersTabButton,role,remove;
    private int x,y,w,h,rightX,rightWidth,infoWidth,scrollTop,scrollBottom,scroll,contentHeight;
    private int ticks,viewAtTicks,page,rows,listTop;
    private boolean playersTab,shapeDirty;
    private UUID selected;

    public WardScreen(WardNetwork.View view){super(Component.translatable("ui.arcane_ward.title"));this.view=view;}
    public BlockPos pos(){return view.pos();}
    public void update(WardNetwork.View packet){
        boolean changedAccess=view.editable()!=packet.editable();view=packet;viewAtTicks=ticks;
        if(changedAccess){shapeDirty=false;rebuildWidgets();return;}
        if(!shapeDirty)updateExtents();
        if(activation!=null){activation.setMessage(activationLabel());activation.active=packet.editable();}
        if(playersTabButton!=null)playersTabButton.setMessage(Component.translatable("ui.arcane_ward.tab_players",packet.allowed().size()));
        clampPage();updateSelection();
    }
    @Override protected void init(){
        controls.clear();Arrays.fill(extents,null);activation=null;preview=null;name=null;role=null;remove=null;
        w=Math.min(604,width-16);h=Math.min(356,height-16);x=(width-w)/2;y=(height-h)/2;
        rightWidth=Math.min(226,Math.max(158,(int)(w*.43)));rightX=x+w-rightWidth-12;
        infoWidth=rightX-x-24;scrollTop=y+59;scrollBottom=y+h-38;
        listTop=y+116;rows=Math.max(1,(y+h-34-listTop)/21);
        barrierTab=addRenderableWidget(Button.builder(Component.translatable("ui.arcane_ward.tab_barrier"),b->tab(false))
            .bounds(rightX,y+12,rightWidth,18).build());
        playersTabButton=addRenderableWidget(Button.builder(Component.translatable("ui.arcane_ward.tab_players",view.allowed().size()),b->tab(true))
            .bounds(rightX,y+34,rightWidth,18).build());
        playersTabButton.visible=view.editable();
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose())
            .bounds(rightX,y+h-27,rightWidth,18).build());
        tab(playersTab);
    }
    private void updateExtents(){
        double[] values={view.shape().east(),view.shape().west(),view.shape().up(),view.shape().down(),view.shape().south(),view.shape().north()};
        for(int i=0;i<extents.length;i++)if(extents[i]!=null&&!extents[i].isFocused())extents[i].setValue(Integer.toString((int)values[i]));
        shapeDirty=false;
    }
    private void tab(boolean players){
        playersTab=view.editable()&&players;scroll=0;shapeDirty=false;
        for(Control control:controls)removeWidget(control.widget());controls.clear();Arrays.fill(extents,null);
        activation=null;preview=null;name=null;role=null;remove=null;
        barrierTab.active=playersTab;playersTabButton.active=!playersTab;
        if(playersTab)buildAccessControls();else buildBarrierControls();
        layoutControls();
    }
    private <T extends AbstractWidget>T control(T widget,int offset){
        controls.add(new Control(widget,offset));addRenderableWidget(widget);return widget;
    }
    private void buildBarrierControls(){
        int offset=0;
        if(view.editable()){
            double[] values={view.shape().east(),view.shape().west(),view.shape().up(),view.shape().down(),view.shape().south(),view.shape().north()};
            int inputWidth=Math.min(58,Math.max(42,rightWidth/4));
            for(int i=0;i<extents.length;i++){
                int inputX=rightX+rightWidth-inputWidth-22;
                var direction=Component.translatable("ui.arcane_ward.direction_"+DIRECTIONS[i]);
                var field=new EditBox(font,inputX,0,inputWidth,18,direction);
                field.setMaxLength(4);field.setFilter(s->s.isEmpty()||s.matches("[0-9]{1,4}"));
                field.setValue(Integer.toString((int)values[i]));field.setResponder(s->shapeDirty=true);
                field.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.extent_limit",view.maxExtent())));
                extents[i]=control(field,offset);
                var decrease=control(Button.builder(Component.literal("-"),b->stepExtent(field,-1))
                    .bounds(inputX-22,0,18,18).build(),offset);
                decrease.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.decrease_extent",direction)));
                var increase=control(Button.builder(Component.literal("+"),b->stepExtent(field,1))
                    .bounds(inputX+inputWidth+4,0,18,18).build(),offset);
                increase.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.increase_extent",direction)));
                offset+=23;
            }
            var apply=Button.builder(Component.translatable("ui.arcane_ward.apply_shape"),b->applyShape())
                .bounds(rightX,0,rightWidth,20).build();control(apply,offset);offset+=25;
            activation=control(Button.builder(activationLabel(),b->{send(5,Boolean.toString(!view.enabled()));b.active=false;})
                .bounds(rightX,0,rightWidth,20).build(),offset);offset+=25;
            activation.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.aircraft_hint")));
        }
        preview=control(Button.builder(Component.translatable("ui.arcane_ward.preview_short"),b->{send(8,"");b.active=false;})
            .bounds(rightX,0,rightWidth,20).build(),offset);offset+=25;
        preview.setTooltip(Tooltip.create(Component.translatable("ui.arcane_ward.preview_hint")));
        preview.active=!WardVisuals.hasPreview();contentHeight=offset;
    }
    private void buildAccessControls(){
        name=control(new EditBox(font,rightX,0,rightWidth,18,Component.translatable("ui.arcane_ward.player_name")),0);
        name.setMaxLength(16);name.setHint(Component.translatable("ui.arcane_ward.player_name"));
        control(Button.builder(Component.translatable("ui.arcane_ward.add_access"),b->addPlayer(3)).bounds(rightX,0,rightWidth,20).build(),25);
        control(Button.builder(Component.translatable("ui.arcane_ward.add_admin"),b->addPlayer(6)).bounds(rightX,0,rightWidth,20).build(),50);
        role=control(Button.builder(Component.translatable("ui.arcane_ward.grant_admin"),b->{
            var entry=selectedEntry();if(entry!=null)send(entry.manager()?7:6,entry.manager()?entry.id().toString():entry.name());
        }).bounds(rightX,0,rightWidth,20).build(),82);
        remove=control(Button.builder(Component.translatable("ui.arcane_ward.remove_selected"),b->{if(selected!=null)send(4,selected.toString());})
            .bounds(rightX,0,rightWidth,20).build(),107);
        control(Button.builder(Component.translatable("ui.arcane_ward.previous_page"),b->{if(page>0){page--;updateSelection();}})
            .bounds(rightX,0,rightWidth,20).build(),139);
        control(Button.builder(Component.translatable("ui.arcane_ward.next_page"),b->{if((page+1)*rows<view.allowed().size()){page++;updateSelection();}})
            .bounds(rightX,0,rightWidth,20).build(),164);
        contentHeight=189;clampPage();updateSelection();
    }
    private void applyShape(){
        for(EditBox field:extents){
            if(field==null||field.getValue().isBlank())return;
            try{int value=Integer.parseInt(field.getValue());if(value<1||value>view.maxExtent()){setFocused(field);return;}}
            catch(NumberFormatException ignored){return;}
        }
        send(9,String.join(",",Arrays.stream(extents).map(EditBox::getValue).toList()));shapeDirty=false;
    }
    private void stepExtent(EditBox field,int change){
        int current;
        try{current=Integer.parseInt(field.getValue());}catch(NumberFormatException ignored){current=1;}
        field.setValue(Integer.toString(Math.clamp(current+change,1,(int)view.maxExtent())));
    }
    private void addPlayer(int action){
        if(name!=null&&!name.getValue().isBlank()){send(action,name.getValue().trim());name.setValue("");}
    }
    private void clampPage(){page=Math.min(page,Math.max(0,(view.allowed().size()-1)/Math.max(1,rows)));}
    private WardNetwork.Allowed selectedEntry(){
        return selected==null?null:view.allowed().stream().filter(entry->entry.id().equals(selected)).findFirst().orElse(null);
    }
    private void updateSelection(){
        var entry=selectedEntry();if(entry==null)selected=null;
        if(role!=null){role.active=entry!=null;role.setMessage(Component.translatable(entry!=null&&entry.manager()?"ui.arcane_ward.demote_short":"ui.arcane_ward.grant_admin"));}
        if(remove!=null)remove.active=entry!=null;
    }
    private void layoutControls(){
        scroll=Math.clamp(scroll,0,Math.max(0,contentHeight-(scrollBottom-scrollTop)));
        for(Control control:controls){var widget=control.widget();widget.setY(scrollTop+control.offset()-scroll);
            widget.visible=widget.getY()>=scrollTop&&widget.getY()+widget.getHeight()<=scrollBottom;}
    }
    @Override public boolean mouseScrolled(double mouseX,double mouseY,double horizontal,double vertical){
        if(mouseX>=rightX&&mouseX<=rightX+rightWidth+8&&mouseY>=scrollTop&&mouseY<=scrollBottom){
            scroll-=(int)Math.round(vertical*23);layoutControls();return true;
        }
        return super.mouseScrolled(mouseX,mouseY,horizontal,vertical);
    }
    @Override public boolean mouseClicked(double mouseX,double mouseY,int button){
        if(playersTab&&button==0&&mouseX>=x+12&&mouseX<rightX-12&&mouseY>=listTop&&mouseY<listTop+rows*21){
            int index=page*rows+(int)(mouseY-listTop)/21;
            if(index<view.allowed().size()){selected=view.allowed().get(index).id();updateSelection();return true;}
        }
        return super.mouseClicked(mouseX,mouseY,button);
    }
    private void send(int action,String value){PacketDistributor.sendToServer(new WardNetwork.Action(view.pos(),action,value));}
    private Component activationLabel(){return Component.translatable(view.enabled()?"ui.arcane_ward.disable":"ui.arcane_ward.enable");}
    @Override public void tick(){
        super.tick();if(++ticks%40==0)send(0,"");
        if(preview!=null)preview.active=!WardVisuals.hasPreview();
        if(minecraft==null||minecraft.player==null||minecraft.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(view.pos()))>100)onClose();
    }
    /** Screen.render normally blurs after our text and before buttons. This panel has its own opaque background. */
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){}
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        g.fill(0,0,width,height,0x8A070A12);g.fill(x,y,x+w,y+h,0xFF121522);
        g.fill(rightX-8,y+2,x+w-1,y+h-1,0xFF1B2030);g.fill(rightX-9,y+9,rightX-8,y+h-9,0xFF3A4B65);
        g.fill(x,y,x+w,y+2,0xFF91C4FA);g.fill(x,y+h-1,x+w,y+h,0xFF587DA7);
        int center=x+12+infoWidth/2;
        g.enableScissor(x+8,y+6,rightX-12,y+h-8);
        centered(g,title,center,y+12,0xE7D4FF);
        centered(g,Component.translatable("ui.arcane_ward.owner",view.ownerName()),center,y+28,0xBCC7DC);
        double ratio=view.capacity()>0?Math.clamp(view.mana()/view.capacity(),0,1):0;
        int bar=x+14,barWidth=infoWidth-4;
        g.fill(bar,y+46,bar+barWidth,y+59,0xFF343D52);
        g.fill(bar,y+46,bar+(int)(barWidth*ratio),y+59,view.mana()>0?0xFF529CDE:0xFF69616E);
        centered(g,Component.literal(String.format(Locale.ROOT,"%.1f%%",ratio*100)),center,y+49,0xFFFFFF);
        int afterMana=centeredWrap(g,Component.translatable("ui.arcane_ward.mana",number(view.mana()),number(view.capacity())),center,y+69,infoWidth,0xDCCBEA);
        double seconds=Math.max(0,view.remainingSeconds()-(view.active()?(ticks-viewAtTicks)/20.0:0));
        String state=!view.enabled()?"ui.arcane_ward.paused":view.active()?"ui.arcane_ward.remaining":"ui.arcane_ward.inactive";
        int afterState=centeredWrap(g,Component.translatable(state,duration(seconds)),center,Math.max(y+87,afterMana+4),infoWidth,!view.enabled()?0xE6BE82:view.active()?0xBAE6D0:0xF1ADA9);
        listTop=Math.max(y+116,afterState+9);rows=Math.max(1,(y+h-34-listTop)/21);clampPage();
        if(playersTab)renderPlayers(g,center);else renderInformation(g,center,seconds,listTop);
        g.disableScissor();
        g.enableScissor(rightX,scrollTop,rightX+rightWidth,scrollBottom);
        if(!playersTab&&view.editable())for(int i=0;i<extents.length;i++){
            int labelY=scrollTop+i*23-scroll+5;
            g.drawString(font,Component.translatable("ui.arcane_ward.direction_"+DIRECTIONS[i]),rightX,labelY,0xD4E4FB,false);
        }
        g.disableScissor();
        if(contentHeight>scrollBottom-scrollTop){
            int track=scrollBottom-scrollTop,thumb=Math.max(12,track*track/contentHeight);
            int thumbY=scrollTop+(int)((track-thumb)*(scroll/(double)Math.max(1,contentHeight-track)));
            g.fill(rightX+rightWidth+3,scrollTop,rightX+rightWidth+5,scrollBottom,0xFF344058);
            g.fill(rightX+rightWidth+3,thumbY,rightX+rightWidth+5,thumbY+thumb,0xFF8DB6E6);
            centered(g,Component.translatable("ui.arcane_ward.scroll_controls"),rightX+rightWidth/2,y+h-37,0xAFC3DC);
        }
        super.render(g,mouseX,mouseY,partial);
    }
    private void renderPlayers(GuiGraphics g,int center){
        if(view.allowed().isEmpty())centeredWrap(g,Component.translatable("ui.arcane_ward.empty"),center,listTop+8,infoWidth,0xBBC3D3);
        else{
            int end=Math.min(view.allowed().size(),(page+1)*rows);
            for(int i=page*rows;i<end;i++){
                var entry=view.allowed().get(i);int rowY=listTop+(i-page*rows)*21;
                boolean chosen=entry.id().equals(selected);
                g.fill(x+12,rowY,x+12+infoWidth,rowY+19,chosen?0xFF344968:0xFF202737);
                String suffix=entry.manager()?"  [Admin]":"";
                centered(g,Component.literal(font.plainSubstrByWidth(entry.name()+suffix,infoWidth-8)),center,rowY+5,entry.manager()?0xBFE3FF:0xDCCBEA);
            }
        }
        centered(g,Component.literal((page+1)+" / "+Math.max(1,(view.allowed().size()+rows-1)/rows)),center,y+h-22,0xAEBED4);
    }
    private void renderInformation(GuiGraphics g,int center,double seconds,int infoY){
        if(!view.enabled())infoY=centeredWrap(g,Component.translatable("ui.arcane_ward.potential",duration(seconds)),center,infoY,infoWidth,0xD8BA8A)+8;
        infoY=centeredWrap(g,Component.translatable("ui.arcane_ward.rounded_hint"),center,infoY,infoWidth,0xC7D9F1)+10;
        var s=view.shape();
        infoY=centeredWrap(g,Component.translatable("ui.arcane_ward.horizontal_dimensions",(int)s.west(),(int)s.east(),(int)s.north(),(int)s.south()),center,infoY,infoWidth,0xAFC3DC)+5;
        infoY=centeredWrap(g,Component.translatable("ui.arcane_ward.vertical_dimensions",(int)s.up(),(int)s.down()),center,infoY,infoWidth,0xAFC3DC)+12;
        if(infoY+30<y+h-12)infoY=centeredWrap(g,Component.translatable("ui.arcane_ward.aircraft_hint"),center,infoY,infoWidth,0xBBC3D3)+10;
        if(infoY+30<y+h-12)centeredWrap(g,Component.translatable(view.editable()?"ui.arcane_ward.channel_hint":"ui.arcane_ward.owner_only"),center,infoY,infoWidth,0xA4C5E8);
    }
    private void centered(GuiGraphics g,Component text,int center,int top,int color){
        g.drawString(font,text,center-font.width(text)/2,top,color,false);
    }
    private int centeredWrap(GuiGraphics g,Component text,int center,int top,int maxWidth,int color){
        for(var line:font.split(text,Math.max(30,maxWidth))){g.drawString(font,line,center-font.width(line)/2,top,color,false);top+=font.lineHeight+2;}
        return top;
    }
    private static String number(double value){return String.format(Locale.ROOT,"%.1f",value);}
    private static String duration(double seconds){long mins=(long)(seconds/60);return mins/60+"h "+mins%60+"min";}
    @Override public boolean isPauseScreen(){return false;}
}

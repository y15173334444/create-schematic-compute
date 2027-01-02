package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.neoforged.fml.ModLoadingContext;

import java.util.concurrent.ConcurrentHashMap;

/** 客户端课程索引。 / Client lesson index. */
public final class TutorialRegistry {
    private record Entry(CustomNodeType owner, NodeTutorial course) {}
    private static final ConcurrentHashMap<String, Entry> CUSTOM = new ConcurrentHashMap<>();

    private TutorialRegistry() {}

    /** 先验证整个脚本，再一次性发布。 / Validate the complete script before publishing it. */
    public static void register(CustomNodeType owner, NodeTutorial course) {
        if (owner == null || CustomNodeRegistry.get(owner.id()) != owner)
            throw new IllegalArgumentException("Use the original registered custom node schema");
        // 公共常量也可能暴露原始 schema，须同时核对加载器当前分发事件的模组。
        // The schema may be public. Also require the mod receiving the active loader event.
        String namespace = ModLoadingContext.get().getActiveNamespace();
        if (!owner.id().startsWith(namespace + ":"))
            throw new IllegalArgumentException("Mod " + namespace + " cannot register a tutorial for " + owner.id());
        TutorialGraphs.validate(course, owner.id());
        CUSTOM.compute(owner.id(), (id, old) -> {
            if (old != null && old.owner == owner)
                throw new IllegalStateException("Duplicate custom node tutorial " + id);
            return new Entry(owner, course);
        });
    }

    // 课程按指南顺序列出。附属可用的示例助手另由 TutorialGraphs 限定。
    // Lessons follow the guide. TutorialGraphs limits the helpers available to addons separately.
    static NodeTutorial builtIn(NodeType type) {
        if (type == null) return null;
        return switch (type) {
            case CONST -> BasicTutorials.CONSTANT;
            case REDSTONE_IN -> InputTutorials.course(type);
            case REDSTONE_OUT -> BasicTutorials.REDSTONE_OUTPUT;
            case ADD -> ArithmeticTutorials.ADD;
            case SUB -> ArithmeticTutorials.SUB;
            case MUL -> ArithmeticTutorials.MUL;
            case DIV -> ArithmeticTutorials.DIV;
            case MOD -> ArithmeticTutorials.MOD;
            case POW -> ArithmeticTutorials.POW;
            case ROOT -> ArithmeticTutorials.ROOT;
            case ABS -> UnaryTutorials.ABS;
            case INTERP -> ArithmeticTutorials.INTERP;
            case CEIL -> UnaryTutorials.CEIL;
            case FLOOR -> UnaryTutorials.FLOOR;
            case GT -> ComparisonTutorials.GT;
            case LT -> ComparisonTutorials.LT;
            case EQ -> ComparisonTutorials.EQ;
            case GE -> ComparisonTutorials.GE;
            case LE -> ComparisonTutorials.LE;
            case PID -> ControlTutorials.PID;
            case PID_POWER -> ControlTutorials.PID_POWER;
            case CLAMP -> ControlTutorials.CLAMP;
            case MAP -> ControlTutorials.MAP;
            case SPEED_CTRL -> SwitchTutorials.SPEED_CTRL;
            case BOOL -> SwitchTutorials.BOOL;
            case GATE -> SwitchTutorials.GATE;
            case OR -> SwitchTutorials.OR;
            case PRIVATE_IN, PRIVATE_OUT, BUS_IN, BUS_OUT -> SignalTutorials.first(type);
            case DELAY, LATCH, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE -> TimingTutorials.course(type);
            case ROUND -> UnaryTutorials.ROUND;
            case SIN -> UnaryTutorials.SIN;
            case COS -> UnaryTutorials.COS;
            case TAN -> UnaryTutorials.TAN;
            case ASIN -> UnaryTutorials.ASIN;
            case ACOS -> UnaryTutorials.ACOS;
            case ATAN2 -> AngleTutorials.ATAN2;
            case SINH -> UnaryTutorials.SINH;
            case COSH -> UnaryTutorials.COSH;
            case SQRT -> UnaryTutorials.SQRT;
            case LN -> UnaryTutorials.LN;
            case LOG -> UnaryTutorials.LOG;
            case EXP -> UnaryTutorials.EXP;
            case SEC -> UnaryTutorials.SEC;
            case CSC -> UnaryTutorials.CSC;
            case COT -> UnaryTutorials.COT;
            case ANGLE_UNWRAP -> AngleTutorials.ANGLE_UNWRAP;
            case DIRECTION -> AngleTutorials.DIRECTION;
            case POSITION -> SpatialTutorials.POSITION;
            case ACCUMULATOR, INTEGRATOR -> TimingTutorials.course(type);
            case FORMULA -> FormulaTutorial.COURSE;
            case POSE_CONVERT -> SpatialTutorials.POSE_CONVERT;
            case KEYBOARD, MOUSE_JOYSTICK, VIEW_ANGLE, MOUSE_BUTTON, GAMEPAD_JOYSTICK, GAMEPAD_BUTTON, GAMEPAD_TRIGGER ->
                InputTutorials.course(type);
            case WORLD_VIEW, ATTITUDE, FORWARD, ACCELERATION, VELOCITY -> InputTutorials.course(type);
            case SPLIT -> InputTutorials.course(type);
            case TEXT, DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER -> DisplayTutorials.course(type);
            case ENCAPSULATION -> EncapTutorials.BOX;
            case ENCAP_INPUT -> EncapTutorials.INPUT;
            case ENCAP_OUTPUT -> EncapTutorials.OUTPUT;
            case TARGET_OUT -> InputTutorials.course(type);
            case TX_OUT -> SwitchTutorials.TX_OUT;
            case MOVE, ROTATE, WAIT -> TimingTutorials.course(type);
            case CLUTCH -> GearboxTutorials.CLUTCH;
            case ENCODER -> GearboxTutorials.ENCODER;
            case DEBUG_SIGNAL_GEN, DEBUG_PROBE -> InputTutorials.course(type);
            case RELAY_A -> SwitchTutorials.RELAY_A;
            case RELAY_B -> SwitchTutorials.RELAY_B;
            case COMMENT -> CommentTutorial.COURSE;
            case STRESS, RPM -> InputTutorials.course(type);
            case MUSIC -> InputTutorials.course(type);
            case AMP -> AmplifierTutorial.COURSE;
            case WSHAPE -> WaveShaperTutorial.COURSE;
            case CHANNEL -> ChannelSplitTutorial.COURSE;
            case SPEAKER_PLAY -> SpeakerPlayTutorial.COURSE;
            case AND -> SwitchTutorials.AND;
            case VEC3_CONST -> VectorTutorials.CONSTANT;
            case VEC3_JOIN -> VectorTutorials.JOIN;
            case VEC3_SPLIT -> InputTutorials.course(type);
            case VEC3_ADD -> VectorTutorials.ADD;
            case VEC3_SUB -> VectorTutorials.SUB;
            case VEC3_SCALE -> VectorTutorials.SCALE;
            case VEC3_DOT -> VectorTutorials.DOT;
            case VEC3_CROSS -> VectorTutorials.CROSS;
            case VEC3_LENGTH -> VectorTutorials.LENGTH;
            case VEC3_NORMALIZE -> VectorTutorials.NORMALIZE;
            case CUSTOM -> null;
        };
    }

    static NodeTutorial find(NodeType type, String customId) {
        if (type != NodeType.CUSTOM) return builtIn(type);
        if (customId == null) return null;
        Entry entry = CUSTOM.get(customId);
        // 提供方卸载或重新注册后，旧脚本不能套用到同名新节点上。
        // Do not reuse a stale lesson after its provider is removed or replaced.
        return entry != null && entry.owner == CustomNodeRegistry.get(customId) ? entry.course : null;
    }

    /** 自定义课程表的只读快照（课程键枚举用）。 / Read-only snapshot of the custom course table (course-key enumeration). */
    static java.util.Map<String, NodeTutorial> customCourses() {
        var map = new java.util.HashMap<String, NodeTutorial>();
        CUSTOM.forEach((id, entry) -> map.put(id, entry.course));
        return map;
    }

    static void clearForTests() {
        CUSTOM.clear();
    }
}

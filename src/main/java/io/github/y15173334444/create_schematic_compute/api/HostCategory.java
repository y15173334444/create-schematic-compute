package io.github.y15173334444.create_schematic_compute.api;

/**
 * 宿主通过 {@link HostAdmission} 按类目准入，也可排除其中的个别节点类型。
 * 附属注册的菜单分组共用 {@link #CUSTOM} 准入类目。
 *
 * <p>Hosts use {@link HostAdmission} to admit categories and exclude individual node types.
 * All addon menu groups share the {@link #CUSTOM} admission category.</p>
 */
public enum HostCategory {
    /** 常量及红石、私有信号和总线输入。 / Constants and redstone, private signal and bus inputs. */
    VALUES,
    /** 算术、取整、幂、开方和对数等运算。 / Arithmetic, rounding, powers, roots and logarithms. */
    MATH_BASIC,
    /** 公式脚本、比较路由及两点间的方向和距离。
     *  / Formula scripts, comparison routing, and direction and distance between two points. */
    MATH_ADVANCED,
    /** 三角函数、双曲函数和角度差。 / Trigonometric and hyperbolic functions and angular differences. */
    TRIG,
    /** 数值比较、布尔运算、逻辑门和继电器。 / Comparisons, Boolean operations, gates and relays. */
    LOGIC,
    /** PID 控制、限幅和区间映射。 / PID control, clamping and range mapping. */
    CONTROL,
    /** 累加器和积分器。 / Accumulators and integrators. */
    SEQUENTIAL_ACC,
    /** 延时、锁存、触发器、脉冲延长、循环和保险丝。 / Delays, latches, flip-flops, pulse extenders, loops and fuses. */
    SEQUENTIAL_STATE,
    /** 键盘、鼠标和手柄输入。 / Keyboard, mouse and gamepad inputs. */
    INPUT_CTRL,
    /** 玩家视角差和世界视角。 / Relative and world-space player view angles. */
    INPUT_VIEW,
    /** 姿态、朝向、加速度、速度和位置读数。 / Attitude, heading, acceleration, velocity and position readings. */
    INPUT_MOTION,
    /** 姿态换算和信号正负分离。 / Pose conversion and splitting a signal by sign. */
    INPUT_POSE,
    /** 齿轮箱的移动、旋转、等待、离合控制和编码器反馈。
     *  / Gearbox movement, rotation, wait commands, clutch control and encoder feedback. */
    GEARBOX,
    /** 可编程变速器的目标转速输出。 / Target RPM output for the programmable transmission. */
    TRANSMISSION,
    /** 根据转速和方向计算带符号的转速。 / Signed RPM computed from speed and direction. */
    SPEED,
    /** 动力网络的应力和转速读数。 / Kinetic network stress and RPM readings. */
    KINETIC,
    /** 红石、私有信号和总线输出。 / Redstone, private signal and bus outputs. */
    OUTPUT,
    /** 曲目、增益、波形整形、声道拆分、音频频段发布和播放。
     *  / Music, gain, wave shaping, channel splitting, audio band publishing and playback. */
    AUDIO,
    /** 雷达目标的位置、实体 ID 和距离。 / Radar target position, entity ID and distance. */
    RADAR,
    /** 文本、数据、图像、序列帧和 HUD 俯仰刻度。 / Text, data, images, image sequences and the HUD pitch ladder. */
    DISPLAY,
    /** 封装节点及其子图的输入和输出节点。 / Encapsulation nodes and their subgraph inputs and outputs. */
    STRUCTURE,
    /** 信号发生器、信号探针和注释。 / Signal generators, probes and comments. */
    DEBUG,
    /** 自定义节点。使用 {@link CustomNodes#registerCategory} 分组后，仍须通过
     *  {@link CustomNodes#admitToHost} 将每个节点 ID 加入宿主名单。
     *  / Custom nodes. Even when grouped via {@link CustomNodes#registerCategory}, each node ID
     *  must be added to the host roster via {@link CustomNodes#admitToHost}. */
    CUSTOM,
    /** 三维向量的构造、拆分和运算。
     *  / Construction, decomposition and arithmetic for three-dimensional vectors. */
    VECTOR
}

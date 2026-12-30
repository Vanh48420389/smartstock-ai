import { useMemo, useRef, useState } from 'react';
import { ContactShadows, Grid, Html, OrbitControls, RoundedBox } from '@react-three/drei';
import { Canvas, useFrame } from '@react-three/fiber';
import * as THREE from 'three';
import {
  ZONE_STATUS_COLORS,
  type WarehouseZoneSummary,
} from '@/features/dashboard/warehouse3dHelpers';

export interface Warehouse3DSceneProps {
  zones: WarehouseZoneSummary[];
  selectedCategory: string | null;
  autoRotate: boolean;
  onSelectCategory: (category: string) => void;
}

interface RackUnitProps {
  zone: WarehouseZoneSummary;
  position: [number, number, number];
  isSelected: boolean;
  onSelect: () => void;
}

const SHELF_LEVELS = [0.22, 0.92, 1.62];
const CRATE_SLOTS_PER_SHELF = 4;

function RackUnit({ zone, position, isSelected, onSelect }: RackUnitProps) {
  const groupRef = useRef<THREE.Group>(null);
  const beaconMatRef = useRef<THREE.MeshStandardMaterial>(null);
  const [hovered, setHovered] = useState(false);

  const statusColor = ZONE_STATUS_COLORS[zone.status];

  const crateSlots = useMemo(() => {
    const slots: Array<{ key: string; pos: [number, number, number]; filled: boolean }> = [];
    let index = 0;
    for (let level = 0; level < SHELF_LEVELS.length; level += 1) {
      for (let col = 0; col < CRATE_SLOTS_PER_SHELF; col += 1) {
        const x = (col - 1.5) * 0.42;
        const y = SHELF_LEVELS[level] + 0.25;
        const z = (level % 2 === 0 ? -0.02 : 0.02);
        slots.push({
          key: `${level}-${col}`,
          pos: [x, y, z],
          filled: index < zone.crateCount,
        });
        index += 1;
      }
    }
    return slots;
  }, [zone.crateCount]);

  useFrame((state, delta) => {
    if (groupRef.current) {
      const targetY = isSelected ? 0.16 : hovered ? 0.08 : 0;
      const targetScale = isSelected ? 1.04 : hovered ? 1.02 : 1;
      groupRef.current.position.y = THREE.MathUtils.lerp(
        groupRef.current.position.y,
        targetY,
        Math.min(1, delta * 8)
      );
      const nextScale = THREE.MathUtils.lerp(
        groupRef.current.scale.x,
        targetScale,
        Math.min(1, delta * 8)
      );
      groupRef.current.scale.set(nextScale, nextScale, nextScale);
    }

    if (beaconMatRef.current) {
      const baseIntensity = isSelected ? 2.1 : hovered ? 1.6 : 1.0;
      if (zone.status === 'CRITICAL') {
        const pulse = 0.65 + Math.sin(state.clock.elapsedTime * 4.5) * 0.65;
        beaconMatRef.current.emissiveIntensity = baseIntensity + pulse;
      } else {
        beaconMatRef.current.emissiveIntensity = baseIntensity;
      }
    }
  });

  const frameColor = isSelected ? '#38BDF8' : hovered ? '#64748B' : '#334155';

  return (
    <group
      ref={groupRef}
      position={position}
      onClick={(e) => {
        e.stopPropagation();
        onSelect();
      }}
      onPointerOver={(e) => {
        e.stopPropagation();
        setHovered(true);
        document.body.style.cursor = 'pointer';
      }}
      onPointerOut={() => {
        setHovered(false);
        document.body.style.cursor = 'auto';
      }}
    >
      {/* Floor Zone Base Pad */}
      <RoundedBox args={[2.1, 0.06, 1.15]} radius={0.02} position={[0, 0.03, 0]}>
        <meshStandardMaterial
          color={isSelected ? '#1E3A5F' : '#1E293B'}
          emissive={isSelected ? statusColor : '#000000'}
          emissiveIntensity={isSelected ? 0.25 : 0}
          roughness={0.5}
          metalness={0.35}
        />
      </RoundedBox>

      {/* 4 Steel Vertical Posts */}
      {(
        [
          [-0.92, 1.22, -0.44],
          [0.92, 1.22, -0.44],
          [-0.92, 1.22, 0.44],
          [0.92, 1.22, 0.44],
        ] as Array<[number, number, number]>
      ).map((postPos, idx) => (
        <mesh key={idx} position={postPos} castShadow>
          <boxGeometry args={[0.07, 2.38, 0.07]} />
          <meshStandardMaterial color={frameColor} metalness={0.7} roughness={0.3} />
        </mesh>
      ))}

      {/* 3 Horizontal Shelf Decks */}
      {SHELF_LEVELS.map((y, idx) => (
        <mesh key={idx} position={[0, y, 0]} receiveShadow>
          <boxGeometry args={[1.92, 0.06, 0.92]} />
          <meshStandardMaterial color="#475569" metalness={0.55} roughness={0.4} />
        </mesh>
      ))}

      {/* Top Crossbar + Glowing Status LED Strip */}
      <mesh position={[0, 2.36, 0]}>
        <boxGeometry args={[1.92, 0.08, 0.92]} />
        <meshStandardMaterial color="#1E293B" metalness={0.6} roughness={0.3} />
      </mesh>
      <RoundedBox args={[1.76, 0.09, 0.14]} radius={0.03} position={[0, 2.43, 0.4]}>
        <meshStandardMaterial
          ref={beaconMatRef}
          color={statusColor}
          emissive={statusColor}
          emissiveIntensity={1.2}
          roughness={0.2}
        />
      </RoundedBox>

      {/* Real-Data Stacked Cargo Crates */}
      {crateSlots.map((slot) =>
        slot.filled ? (
          <RoundedBox
            key={slot.key}
            args={[0.35, 0.42, 0.62]}
            radius={0.035}
            position={slot.pos}
            castShadow
            receiveShadow
          >
            <meshStandardMaterial
              color={zone.accentColor}
              roughness={0.38}
              metalness={0.12}
              emissive={isSelected ? zone.accentColor : '#000000'}
              emissiveIntensity={isSelected ? 0.15 : 0}
            />
          </RoundedBox>
        ) : (
          <mesh key={slot.key} position={[slot.pos[0], slot.pos[1] - 0.18, slot.pos[2]]}>
            <boxGeometry args={[0.3, 0.02, 0.52]} />
            <meshStandardMaterial
              color={zone.status === 'CRITICAL' ? '#EF4444' : '#334155'}
              opacity={zone.status === 'CRITICAL' ? 0.45 : 0.25}
              transparent
            />
          </mesh>
        )
      )}

      {/* Floating Crisp HUD Label */}
      <Html position={[0, 2.88, 0]} center distanceFactor={11} style={{ pointerEvents: 'none' }}>
        <div
          className={`whitespace-nowrap rounded-lg border border-solid px-2.5 py-1 text-center shadow-lg backdrop-blur-md transition-all ${
            isSelected
              ? 'border-teal-400 bg-slate-900/95 text-white'
              : 'border-slate-700/80 bg-slate-900/85 text-slate-100'
          }`}
        >
          <div className="flex items-center justify-center gap-1.5 text-[11px] font-semibold">
            <span
              className="inline-block h-2 w-2 rounded-full"
              style={{ backgroundColor: statusColor }}
            />
            <span>{zone.category}</span>
          </div>
          <div className="mt-0.5 text-[10px] tabular-nums text-slate-300">
            {zone.skuCount} SKU · Tồn {zone.totalUnits.toLocaleString('vi-VN')}
          </div>
        </div>
      </Html>
    </group>
  );
}

export default function Warehouse3DScene({
  zones,
  selectedCategory,
  autoRotate,
  onSelectCategory,
}: Warehouse3DSceneProps) {
  const layoutPositions = useMemo(() => {
    const count = zones.length;
    if (count <= 3) {
      return zones.map((_, i): [number, number, number] => [(i - (count - 1) / 2) * 2.8, 0, 0]);
    }
    const backCount = Math.ceil(count / 2);
    const frontCount = count - backCount;
    return zones.map((_, i): [number, number, number] => {
      if (i < backCount) {
        return [(i - (backCount - 1) / 2) * 2.75, 0, -1.55];
      }
      const frontIdx = i - backCount;
      return [(frontIdx - (frontCount - 1) / 2) * 2.75, 0, 1.55];
    });
  }, [zones]);

  return (
    <Canvas
      shadows
      dpr={[1, 2]}
      camera={{ position: [6.8, 5.8, 7.6], fov: 38 }}
      className="h-full w-full"
    >
      <color attach="background" args={['#0B1324']} />
      <fog attach="fog" args={['#0B1324', 14, 28]} />

      <ambientLight intensity={0.7} />
      <directionalLight
        position={[8, 12, 7]}
        intensity={1.35}
        castShadow
        shadow-mapSize-width={1024}
        shadow-mapSize-height={1024}
      />
      <pointLight position={[-6, 5, -4]} intensity={0.7} color="#2DD4BF" />
      <pointLight position={[6, 4, 6]} intensity={0.5} color="#38BDF8" />

      <Grid
        position={[0, -0.01, 0]}
        args={[22, 22]}
        cellSize={0.75}
        cellThickness={0.6}
        cellColor="#1E293B"
        sectionSize={3}
        sectionThickness={1.1}
        sectionColor="#0D9488"
        fadeDistance={20}
        fadeStrength={1.2}
      />

      {zones.map((zone, index) => (
        <RackUnit
          key={zone.category}
          zone={zone}
          position={layoutPositions[index] ?? [0, 0, 0]}
          isSelected={selectedCategory === zone.category}
          onSelect={() => onSelectCategory(zone.category)}
        />
      ))}

      <ContactShadows position={[0, 0, 0]} opacity={0.45} scale={16} blur={2.2} far={6} />

      <OrbitControls
        makeDefault
        enableDamping
        dampingFactor={0.07}
        enablePan={false}
        minDistance={5.5}
        maxDistance={15}
        minPolarAngle={Math.PI / 6}
        maxPolarAngle={Math.PI / 2.2}
        autoRotate={autoRotate}
        autoRotateSpeed={0.65}
      />
    </Canvas>
  );
}

import { useEffect, useMemo, useRef, useState } from 'react';
import { ContactShadows, Grid, Html, OrbitControls, RoundedBox } from '@react-three/drei';
import { Canvas, useFrame, useThree } from '@react-three/fiber';
import * as THREE from 'three';
import type { OrbitControls as OrbitControlsImpl } from 'three-stdlib';
import {
  MAX_CRATES_PER_RACK,
  TWIN_STATUS_COLORS,
  computeHeatColor,
  getRackPosition,
  type TwinProductSnapshot,
  type TwinThemeMode,
  type TwinZoneSnapshot,
  type WarehouseStationId,
} from '@/features/warehouse-3d/warehouseDigitalTwinHelpers';

export interface TwinCameraRequest {
  pos: [number, number, number];
  lookAt: [number, number, number];
  seq: number;
}

export interface WarehouseDigitalTwinSceneProps {
  zones: TwinZoneSnapshot[];
  activeStation: WarehouseStationId;
  selectedCategory: string | null;
  highlightedProduct: TwinProductSnapshot | null;
  heatmapMode: boolean;
  themeMode: TwinThemeMode;
  reducedMotion: boolean;
  last7dReceiptsCount: number;
  last7dIssuesCount: number;
  totalAlertCount: number;
  outOfStockCount: number;
  cameraRequest: TwinCameraRequest;
  onSelectStation: (station: Exclude<WarehouseStationId, 'overview'>) => void;
  onSelectCategory: (category: string) => void;
  onUserInteract: () => void;
}

const SHELF_LEVELS = [0.22, 0.92, 1.62];
const CRATE_SLOTS_PER_SHELF = 4;
const MAX_RACKS = 6;
const MAX_INSTANCES = MAX_RACKS * MAX_CRATES_PER_RACK;

function CameraRig({
  cameraRequest,
  reducedMotion,
  onUserInteract,
}: {
  cameraRequest: TwinCameraRequest;
  reducedMotion: boolean;
  onUserInteract: () => void;
}) {
  const { camera } = useThree();
  const controlsRef = useRef<OrbitControlsImpl | null>(null);
  const activeGoalRef = useRef<{
    pos: THREE.Vector3;
    lookAt: THREE.Vector3;
    active: boolean;
  }>({
    pos: new THREE.Vector3(...cameraRequest.pos),
    lookAt: new THREE.Vector3(...cameraRequest.lookAt),
    active: false,
  });

  useEffect(() => {
    activeGoalRef.current = {
      pos: new THREE.Vector3(...cameraRequest.pos),
      lookAt: new THREE.Vector3(...cameraRequest.lookAt),
      active: true,
    };
    if (reducedMotion && controlsRef.current) {
      camera.position.copy(activeGoalRef.current.pos);
      controlsRef.current.target.copy(activeGoalRef.current.lookAt);
      controlsRef.current.update();
      activeGoalRef.current.active = false;
    }
  }, [cameraRequest.seq, cameraRequest.pos, cameraRequest.lookAt, reducedMotion, camera]);

  useFrame((_, delta) => {
    const goal = activeGoalRef.current;
    const controls = controlsRef.current;
    if (!goal.active || !controls) {
      return;
    }
    const alpha = Math.min(1, delta * 4.2);
    camera.position.lerp(goal.pos, alpha);
    controls.target.lerp(goal.lookAt, alpha);
    controls.update();

    if (
      camera.position.distanceTo(goal.pos) < 0.05 &&
      controls.target.distanceTo(goal.lookAt) < 0.05
    ) {
      camera.position.copy(goal.pos);
      controls.target.copy(goal.lookAt);
      controls.update();
      goal.active = false;
    }
  });

  return (
    <OrbitControls
      ref={controlsRef}
      makeDefault
      enableDamping
      dampingFactor={0.08}
      minDistance={3.8}
      maxDistance={24}
      minPolarAngle={Math.PI / 10}
      maxPolarAngle={Math.PI / 2.15}
      onStart={() => {
        activeGoalRef.current.active = false;
        onUserInteract();
      }}
    />
  );
}

function InstancedCrates({
  zones,
  heatmapMode,
  selectedCategory,
}: {
  zones: TwinZoneSnapshot[];
  heatmapMode: boolean;
  selectedCategory: string | null;
}) {
  const meshRef = useRef<THREE.InstancedMesh>(null);
  const dummy = useMemo(() => new THREE.Object3D(), []);
  const colorObj = useMemo(() => new THREE.Color(), []);

  useEffect(() => {
    const mesh = meshRef.current;
    if (!mesh) {
      return;
    }

    let instanceIndex = 0;
    const totalRacks = zones.length;

    for (const zone of zones) {
      const [rx, , rz] = getRackPosition(zone.rackIndex, totalRacks);
      const isSelected = selectedCategory === zone.category;
      const baseHex = heatmapMode ? computeHeatColor(zone.heatScore) : zone.accentColor;

      let slot = 0;
      for (let level = 0; level < SHELF_LEVELS.length; level += 1) {
        for (let col = 0; col < CRATE_SLOTS_PER_SHELF; col += 1) {
          if (instanceIndex >= MAX_INSTANCES) {
            break;
          }
          if (slot < zone.crateCount) {
            const cx = rx + (col - 1.5) * 0.42;
            const cy = SHELF_LEVELS[level] + 0.25;
            const cz = rz + (level % 2 === 0 ? -0.02 : 0.02);
            const scale = isSelected ? 1.05 : 1.0;
            dummy.position.set(cx, cy, cz);
            dummy.scale.set(scale, scale, scale);
            dummy.rotation.set(0, 0, 0);
            dummy.updateMatrix();
            mesh.setMatrixAt(instanceIndex, dummy.matrix);

            colorObj.set(baseHex);
            if (isSelected) {
              colorObj.offsetHSL(0, 0.05, 0.08);
            }
            mesh.setColorAt(instanceIndex, colorObj);
          } else {
            dummy.position.set(0, -50, 0);
            dummy.scale.set(0.001, 0.001, 0.001);
            dummy.updateMatrix();
            mesh.setMatrixAt(instanceIndex, dummy.matrix);
          }
          slot += 1;
          instanceIndex += 1;
        }
      }
    }

    for (let i = instanceIndex; i < MAX_INSTANCES; i += 1) {
      dummy.position.set(0, -50, 0);
      dummy.scale.set(0.001, 0.001, 0.001);
      dummy.updateMatrix();
      mesh.setMatrixAt(i, dummy.matrix);
    }

    mesh.instanceMatrix.needsUpdate = true;
    if (mesh.instanceColor) {
      mesh.instanceColor.needsUpdate = true;
    }
  }, [zones, heatmapMode, selectedCategory, dummy, colorObj]);

  return (
    <instancedMesh
      ref={meshRef}
      args={[undefined, undefined, MAX_INSTANCES]}
      castShadow
      receiveShadow
    >
      <boxGeometry args={[0.35, 0.41, 0.62]} />
      <meshStandardMaterial roughness={0.36} metalness={0.12} />
    </instancedMesh>
  );
}

function StorageRackFrame({
  zone,
  totalRacks,
  isSelected,
  heatmapMode,
  isDark,
  highlightedProduct,
  reducedMotion,
  onSelect,
}: {
  zone: TwinZoneSnapshot;
  totalRacks: number;
  isSelected: boolean;
  heatmapMode: boolean;
  isDark: boolean;
  highlightedProduct: TwinProductSnapshot | null;
  reducedMotion: boolean;
  onSelect: () => void;
}) {
  const [hovered, setHovered] = useState(false);
  const beaconMatRef = useRef<THREE.MeshStandardMaterial>(null);
  const ringRef = useRef<THREE.Mesh>(null);
  const position = useMemo(
    () => getRackPosition(zone.rackIndex, totalRacks),
    [zone.rackIndex, totalRacks]
  );

  const isHighlighted = highlightedProduct?.category === zone.category;
  const indicatorColor = heatmapMode
    ? computeHeatColor(zone.heatScore)
    : TWIN_STATUS_COLORS[zone.status];

  useFrame((state, delta) => {
    if (beaconMatRef.current) {
      const base = isHighlighted ? 2.4 : isSelected ? 1.8 : hovered ? 1.4 : 0.9;
      if (!reducedMotion && (zone.status === 'CRITICAL' || isHighlighted)) {
        const pulse = 0.55 + Math.sin(state.clock.elapsedTime * 4.5) * 0.55;
        beaconMatRef.current.emissiveIntensity = base + pulse;
      } else {
        beaconMatRef.current.emissiveIntensity = base;
      }
    }
    if (ringRef.current && isHighlighted && !reducedMotion) {
      ringRef.current.rotation.z += delta * 1.6;
    }
  });

  const frameColor = isHighlighted
    ? '#06B6D4'
    : isSelected
      ? '#0EA5E9'
      : isDark
        ? hovered
          ? '#64748B'
          : '#334155'
        : hovered
          ? '#475569'
          : '#64748B';

  const padColor = isSelected
    ? isDark
      ? '#1E3A5F'
      : '#DBEAFE'
    : isDark
      ? '#1E293B'
      : '#F1F5F9';

  return (
    <group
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
      {/* Floor Pad */}
      <RoundedBox args={[2.18, 0.06, 1.22]} radius={0.025} position={[0, 0.03, 0]} receiveShadow>
        <meshStandardMaterial
          color={padColor}
          emissive={isHighlighted ? '#06B6D4' : isSelected ? indicatorColor : '#000000'}
          emissiveIntensity={isHighlighted ? 0.35 : isSelected ? 0.16 : 0}
          roughness={0.5}
          metalness={0.2}
        />
      </RoundedBox>

      {/* Spotlight Ring when SKU is found */}
      {isHighlighted ? (
        <mesh ref={ringRef} rotation={[-Math.PI / 2, 0, 0]} position={[0, 0.08, 0]}>
          <ringGeometry args={[1.38, 1.56, 36]} />
          <meshStandardMaterial
            color="#06B6D4"
            emissive="#06B6D4"
            emissiveIntensity={1.6}
            side={THREE.DoubleSide}
          />
        </mesh>
      ) : null}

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
          <meshStandardMaterial color={frameColor} metalness={0.65} roughness={0.32} />
        </mesh>
      ))}

      {/* 3 Horizontal Shelf Decks */}
      {SHELF_LEVELS.map((y, idx) => (
        <mesh key={idx} position={[0, y, 0]} receiveShadow>
          <boxGeometry args={[1.92, 0.06, 0.92]} />
          <meshStandardMaterial
            color={isDark ? '#475569' : '#94A3B8'}
            metalness={0.45}
            roughness={0.42}
          />
        </mesh>
      ))}

      {/* Top Roof Cap & Status LED Strip */}
      <mesh position={[0, 2.36, 0]}>
        <boxGeometry args={[1.92, 0.08, 0.92]} />
        <meshStandardMaterial color={isDark ? '#1E293B' : '#334155'} metalness={0.5} roughness={0.35} />
      </mesh>
      <RoundedBox args={[1.76, 0.09, 0.14]} radius={0.03} position={[0, 2.43, 0.4]}>
        <meshStandardMaterial
          ref={beaconMatRef}
          color={indicatorColor}
          emissive={indicatorColor}
          emissiveIntensity={1.1}
          roughness={0.2}
        />
      </RoundedBox>

      {/* Floating Rack Label */}
      <Html position={[0, isHighlighted ? 3.1 : 2.86, 0]} center distanceFactor={13} style={{ pointerEvents: 'none' }}>
        <div
          className={`whitespace-nowrap rounded-lg border border-solid px-2.5 py-1 text-center shadow-md backdrop-blur-md ${
            isHighlighted
              ? 'border-cyan-400 bg-cyan-950/95 text-white'
              : isSelected
                ? 'border-teal-400 bg-slate-900/95 text-white'
                : isDark
                  ? 'border-slate-700/80 bg-slate-900/85 text-slate-100'
                  : 'border-slate-300 bg-white/95 text-slate-900'
          }`}
        >
          {isHighlighted && highlightedProduct ? (
            <div className="mb-0.5 text-[10px] font-bold text-cyan-300">
              ★ {highlightedProduct.sku}: {highlightedProduct.stockAtDate} {highlightedProduct.unit}
            </div>
          ) : null}
          <div className="flex items-center justify-center gap-1.5 text-[11px] font-semibold">
            <span
              className="inline-block h-2 w-2 rounded-full"
              style={{ backgroundColor: indicatorColor }}
            />
            <span>{zone.category}</span>
          </div>
          <div className={`mt-0.5 text-[10px] tabular-nums ${isSelected || isDark || isHighlighted ? 'text-slate-300' : 'text-slate-500'}`}>
            {heatmapMode
              ? `Bán 7d: ${zone.sold7d.toLocaleString('vi-VN')}`
              : `${zone.skuCount} SKU · Tồn ${zone.totalUnits.toLocaleString('vi-VN')}`}
          </div>
        </div>
      </Html>
    </group>
  );
}

function StationLabel({
  title,
  metric,
  color,
  isActive,
  isDark,
  y = 2.9,
}: {
  title: string;
  metric: string;
  color: string;
  isActive: boolean;
  isDark: boolean;
  y?: number;
}) {
  return (
    <Html position={[0, y, 0]} center distanceFactor={13} style={{ pointerEvents: 'none' }}>
      <div
        className={`whitespace-nowrap rounded-lg border border-solid px-2.5 py-1 text-center shadow-md backdrop-blur-md ${
          isActive
            ? 'border-teal-400 bg-slate-900/95 text-white'
            : isDark
              ? 'border-slate-700/80 bg-slate-900/85 text-slate-100'
              : 'border-slate-300 bg-white/95 text-slate-900'
        }`}
      >
        <div className="flex items-center justify-center gap-1.5 text-[11px] font-semibold">
          <span className="inline-block h-2 w-2 rounded-full" style={{ backgroundColor: color }} />
          <span>{title}</span>
        </div>
        <div className={`mt-0.5 text-[10px] tabular-nums ${isActive || isDark ? 'text-slate-300' : 'text-slate-500'}`}>
          {metric}
        </div>
      </div>
    </Html>
  );
}

function InboundDockStation({
  isActive,
  isDark,
  receiptsCount,
  onSelect,
}: {
  isActive: boolean;
  isDark: boolean;
  receiptsCount: number;
  onSelect: () => void;
}) {
  const [hovered, setHovered] = useState(false);

  return (
    <group
      position={[-7.8, 0, -0.8]}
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
      {/* Dock Platform */}
      <RoundedBox args={[3.2, 0.28, 4.4]} radius={0.05} position={[0, 0.14, 0]} receiveShadow castShadow>
        <meshStandardMaterial
          color={isActive ? '#0284C7' : isDark ? '#1E293B' : '#CBD5E1'}
          emissive={isActive ? '#0284C7' : '#000000'}
          emissiveIntensity={isActive ? 0.22 : 0}
          roughness={0.6}
        />
      </RoundedBox>

      {/* Delivery Truck Cargo Container */}
      <RoundedBox args={[1.7, 1.65, 2.75]} radius={0.06} position={[0, 1.28, -0.45]} castShadow receiveShadow>
        <meshStandardMaterial color={hovered ? '#E0F2FE' : '#F8FAFC'} roughness={0.3} metalness={0.1} />
      </RoundedBox>
      {/* Teal Stripe on Container */}
      <mesh position={[0.86, 1.28, -0.45]}>
        <boxGeometry args={[0.02, 0.36, 2.5]} />
        <meshStandardMaterial color="#0D9488" />
      </mesh>
      <mesh position={[-0.86, 1.28, -0.45]}>
        <boxGeometry args={[0.02, 0.36, 2.5]} />
        <meshStandardMaterial color="#0D9488" />
      </mesh>

      {/* Truck Cab */}
      <RoundedBox args={[1.55, 1.2, 1.05]} radius={0.08} position={[0, 1.05, 1.48]} castShadow>
        <meshStandardMaterial color="#0284C7" roughness={0.3} metalness={0.25} />
      </RoundedBox>
      {/* Windshield */}
      <mesh position={[0, 1.26, 2.01]}>
        <boxGeometry args={[1.3, 0.5, 0.04]} />
        <meshStandardMaterial color="#0F172A" roughness={0.1} metalness={0.8} />
      </mesh>

      {/* Wheels */}
      {(
        [
          [-0.78, 0.45, -1.2],
          [0.78, 0.45, -1.2],
          [-0.78, 0.45, 0.35],
          [0.78, 0.45, 0.35],
          [-0.78, 0.45, 1.55],
          [0.78, 0.45, 1.55],
        ] as Array<[number, number, number]>
      ).map((wPos, idx) => (
        <mesh key={idx} position={wPos} rotation={[0, 0, Math.PI / 2]} castShadow>
          <cylinderGeometry args={[0.26, 0.26, 0.2, 16]} />
          <meshStandardMaterial color="#0F172A" roughness={0.8} />
        </mesh>
      ))}

      {/* Safety Bollards */}
      <mesh position={[1.3, 0.58, 1.8]} castShadow>
        <cylinderGeometry args={[0.08, 0.08, 0.65, 12]} />
        <meshStandardMaterial color="#F59E0B" />
      </mesh>
      <mesh position={[1.3, 0.58, -1.8]} castShadow>
        <cylinderGeometry args={[0.08, 0.08, 0.65, 12]} />
        <meshStandardMaterial color="#F59E0B" />
      </mesh>

      <StationLabel
        title="Bến Nhập hàng"
        metric={`${receiptsCount} phiếu nhập (7d)`}
        color="#0284C7"
        isActive={isActive}
        isDark={isDark}
        y={2.75}
      />
    </group>
  );
}

function OutboundConveyorStation({
  isActive,
  isDark,
  issuesCount,
  reducedMotion,
  onSelect,
}: {
  isActive: boolean;
  isDark: boolean;
  issuesCount: number;
  reducedMotion: boolean;
  onSelect: () => void;
}) {
  const boxRefs = useRef<Array<THREE.Mesh | null>>([]);

  useFrame((state) => {
    if (reducedMotion) {
      return;
    }
    const t = state.clock.elapsedTime;
    boxRefs.current.forEach((box, idx) => {
      if (!box) {
        return;
      }
      const progress = ((t * 0.42 + idx / 3) % 1) * 3.2 - 1.6;
      box.position.z = progress;
    });
  });

  return (
    <group
      position={[7.8, 0, -0.8]}
      onClick={(e) => {
        e.stopPropagation();
        onSelect();
      }}
      onPointerOver={(e) => {
        e.stopPropagation();
        document.body.style.cursor = 'pointer';
      }}
      onPointerOut={() => {
        document.body.style.cursor = 'auto';
      }}
    >
      {/* Base Pad */}
      <RoundedBox args={[2.9, 0.22, 4.4]} radius={0.05} position={[0, 0.11, 0]} receiveShadow castShadow>
        <meshStandardMaterial
          color={isActive ? '#2563EB' : isDark ? '#1E293B' : '#CBD5E1'}
          emissive={isActive ? '#2563EB' : '#000000'}
          emissiveIntensity={isActive ? 0.2 : 0}
          roughness={0.55}
        />
      </RoundedBox>

      {/* Conveyor Rails */}
      <mesh position={[-0.58, 0.85, 0]} castShadow>
        <boxGeometry args={[0.12, 0.18, 3.8]} />
        <meshStandardMaterial color="#334155" metalness={0.7} roughness={0.3} />
      </mesh>
      <mesh position={[0.58, 0.85, 0]} castShadow>
        <boxGeometry args={[0.12, 0.18, 3.8]} />
        <meshStandardMaterial color="#334155" metalness={0.7} roughness={0.3} />
      </mesh>
      {/* Conveyor Belt Surface */}
      <mesh position={[0, 0.82, 0]} receiveShadow>
        <boxGeometry args={[1.05, 0.1, 3.7]} />
        <meshStandardMaterial color="#0F172A" roughness={0.85} />
      </mesh>

      {/* Support Legs */}
      {(
        [
          [-0.55, 0.48, -1.45],
          [0.55, 0.48, -1.45],
          [-0.55, 0.48, 1.45],
          [0.55, 0.48, 1.45],
        ] as Array<[number, number, number]>
      ).map((pos, idx) => (
        <mesh key={idx} position={pos}>
          <boxGeometry args={[0.1, 0.65, 0.1]} />
          <meshStandardMaterial color="#475569" metalness={0.6} roughness={0.35} />
        </mesh>
      ))}

      {/* Outbound Arch Gate */}
      <mesh position={[-0.78, 1.45, 1.55]} castShadow>
        <boxGeometry args={[0.14, 1.5, 0.18]} />
        <meshStandardMaterial color="#1E3A5F" />
      </mesh>
      <mesh position={[0.78, 1.45, 1.55]} castShadow>
        <boxGeometry args={[0.14, 1.5, 0.18]} />
        <meshStandardMaterial color="#1E3A5F" />
      </mesh>
      <RoundedBox args={[1.72, 0.24, 0.28]} radius={0.04} position={[0, 2.25, 1.55]} castShadow>
        <meshStandardMaterial color="#2563EB" emissive="#2563EB" emissiveIntensity={isActive ? 0.5 : 0.15} />
      </RoundedBox>

      {/* Gliding Boxes */}
      {[0, 1, 2].map((idx) => (
        <mesh
          key={idx}
          ref={(el) => {
            boxRefs.current[idx] = el;
          }}
          position={[0, 1.12, (idx - 1) * 1.1]}
          castShadow
        >
          <boxGeometry args={[0.52, 0.48, 0.56]} />
          <meshStandardMaterial color={idx === 1 ? '#38BDF8' : '#0EA5E9'} roughness={0.35} />
        </mesh>
      ))}

      <StationLabel
        title="Băng chuyền Xuất kho"
        metric={`${issuesCount} phiếu xuất (7d)`}
        color="#2563EB"
        isActive={isActive}
        isDark={isDark}
        y={2.9}
      />
    </group>
  );
}

function AiVisionStation({
  isActive,
  isDark,
  reducedMotion,
  onSelect,
}: {
  isActive: boolean;
  isDark: boolean;
  reducedMotion: boolean;
  onSelect: () => void;
}) {
  const laserRef = useRef<THREE.Mesh>(null);

  useFrame((state) => {
    if (!laserRef.current || reducedMotion) {
      return;
    }
    laserRef.current.position.z = Math.sin(state.clock.elapsedTime * 2.4) * 0.65;
  });

  return (
    <group
      position={[-5.4, 0, 5.4]}
      onClick={(e) => {
        e.stopPropagation();
        onSelect();
      }}
      onPointerOver={(e) => {
        e.stopPropagation();
        document.body.style.cursor = 'pointer';
      }}
      onPointerOut={() => {
        document.body.style.cursor = 'auto';
      }}
    >
      {/* Platform */}
      <RoundedBox args={[2.8, 0.16, 2.4]} radius={0.05} position={[0, 0.08, 0]} receiveShadow>
        <meshStandardMaterial
          color={isActive ? '#0F766E' : isDark ? '#1E293B' : '#CCFBF1'}
          roughness={0.5}
        />
      </RoundedBox>

      {/* Scanner Desk */}
      <RoundedBox args={[1.9, 0.85, 1.5]} radius={0.04} position={[0, 0.56, 0]} castShadow>
        <meshStandardMaterial color={isDark ? '#334155' : '#FFFFFF'} roughness={0.35} />
      </RoundedBox>

      {/* Invoice Document Sheet */}
      <mesh position={[0, 1.0, 0]} rotation={[-Math.PI / 2, 0, 0.08]}>
        <planeGeometry args={[1.05, 1.35]} />
        <meshStandardMaterial color="#F8FAFC" roughness={0.8} />
      </mesh>
      <mesh position={[0, 1.01, -0.35]} rotation={[-Math.PI / 2, 0, 0.08]}>
        <planeGeometry args={[0.75, 0.12]} />
        <meshStandardMaterial color="#0D9488" />
      </mesh>

      {/* Overhead Arch */}
      <mesh position={[-0.9, 1.65, 0]}>
        <boxGeometry args={[0.1, 1.35, 0.14]} />
        <meshStandardMaterial color="#0F172A" metalness={0.7} roughness={0.25} />
      </mesh>
      <mesh position={[0.9, 1.65, 0]}>
        <boxGeometry args={[0.1, 1.35, 0.14]} />
        <meshStandardMaterial color="#0F172A" metalness={0.7} roughness={0.25} />
      </mesh>
      <RoundedBox args={[1.95, 0.14, 0.24]} radius={0.03} position={[0, 2.3, 0]}>
        <meshStandardMaterial color="#14B8A6" emissive="#14B8A6" emissiveIntensity={0.6} />
      </RoundedBox>

      {/* Sweeping Laser Plane */}
      <mesh ref={laserRef} position={[0, 1.62, 0]}>
        <boxGeometry args={[1.65, 1.2, 0.025]} />
        <meshStandardMaterial
          color="#2DD4BF"
          emissive="#2DD4BF"
          emissiveIntensity={1.6}
          transparent
          opacity={0.38}
        />
      </mesh>

      <StationLabel
        title="AI Quét hóa đơn"
        metric="Gemini Vision OCR"
        color="#14B8A6"
        isActive={isActive}
        isDark={isDark}
        y={2.95}
      />
    </group>
  );
}

function AiAlertsCoreStation({
  isActive,
  isDark,
  totalAlertCount,
  outOfStockCount,
  reducedMotion,
  onSelect,
}: {
  isActive: boolean;
  isDark: boolean;
  totalAlertCount: number;
  outOfStockCount: number;
  reducedMotion: boolean;
  onSelect: () => void;
}) {
  const coreRef = useRef<THREE.Mesh>(null);
  const ring1Ref = useRef<THREE.Mesh>(null);
  const ring2Ref = useRef<THREE.Mesh>(null);

  const coreColor =
    outOfStockCount > 0 ? '#EF4444' : totalAlertCount > 0 ? '#F59E0B' : '#10B981';

  useFrame((state, delta) => {
    if (reducedMotion) {
      return;
    }
    if (coreRef.current) {
      coreRef.current.rotation.y += delta * 1.1;
      coreRef.current.position.y = 2.0 + Math.sin(state.clock.elapsedTime * 2.2) * 0.14;
    }
    if (ring1Ref.current) {
      ring1Ref.current.rotation.z += delta * 0.9;
    }
    if (ring2Ref.current) {
      ring2Ref.current.rotation.x -= delta * 0.7;
    }
  });

  return (
    <group
      position={[0, 0, -5.8]}
      onClick={(e) => {
        e.stopPropagation();
        onSelect();
      }}
      onPointerOver={(e) => {
        e.stopPropagation();
        document.body.style.cursor = 'pointer';
      }}
      onPointerOut={() => {
        document.body.style.cursor = 'auto';
      }}
    >
      {/* Pedestal */}
      <mesh position={[0, 0.25, 0]} castShadow receiveShadow>
        <cylinderGeometry args={[1.2, 1.45, 0.5, 24]} />
        <meshStandardMaterial color={isDark ? '#1E293B' : '#E2E8F0'} roughness={0.4} metalness={0.35} />
      </mesh>
      <mesh position={[0, 0.56, 0]}>
        <cylinderGeometry args={[0.92, 0.98, 0.14, 24]} />
        <meshStandardMaterial color={coreColor} emissive={coreColor} emissiveIntensity={0.7} />
      </mesh>

      {/* Floating AI Core Octahedron */}
      <mesh ref={coreRef} position={[0, 2.0, 0]} castShadow>
        <octahedronGeometry args={[0.72, 0]} />
        <meshStandardMaterial
          color={coreColor}
          emissive={coreColor}
          emissiveIntensity={0.85}
          roughness={0.18}
          metalness={0.35}
        />
      </mesh>

      {/* Orbiting Rings */}
      <mesh ref={ring1Ref} position={[0, 2.0, 0]} rotation={[Math.PI / 2.4, 0.2, 0]}>
        <torusGeometry args={[1.25, 0.045, 12, 48]} />
        <meshStandardMaterial color="#2DD4BF" emissive="#2DD4BF" emissiveIntensity={0.8} />
      </mesh>
      <mesh ref={ring2Ref} position={[0, 2.0, 0]} rotation={[Math.PI / 3.2, -0.5, 0.4]}>
        <torusGeometry args={[1.5, 0.035, 12, 48]} />
        <meshStandardMaterial color={coreColor} emissive={coreColor} emissiveIntensity={0.55} />
      </mesh>

      <StationLabel
        title="Lõi Cảnh báo AI"
        metric={
          totalAlertCount > 0
            ? `${totalAlertCount} mặt hàng cần chú ý`
            : 'Kho an toàn 100%'
        }
        color={coreColor}
        isActive={isActive}
        isDark={isDark}
        y={3.6}
      />
    </group>
  );
}

function LedgerTerminalStation({
  isActive,
  isDark,
  onSelect,
}: {
  isActive: boolean;
  isDark: boolean;
  onSelect: () => void;
}) {
  return (
    <group
      position={[5.4, 0, 5.4]}
      onClick={(e) => {
        e.stopPropagation();
        onSelect();
      }}
      onPointerOver={(e) => {
        e.stopPropagation();
        document.body.style.cursor = 'pointer';
      }}
      onPointerOut={() => {
        document.body.style.cursor = 'auto';
      }}
    >
      {/* Platform */}
      <RoundedBox args={[2.7, 0.16, 2.3]} radius={0.05} position={[0, 0.08, 0]} receiveShadow>
        <meshStandardMaterial
          color={isActive ? '#4338CA' : isDark ? '#1E293B' : '#E0E7FF'}
          roughness={0.5}
        />
      </RoundedBox>

      {/* Stacked Immutable Ledger Blocks */}
      {[0, 1, 2, 3].map((idx) => (
        <RoundedBox
          key={idx}
          args={[1.15 - idx * 0.08, 0.3, 1.15 - idx * 0.08]}
          radius={0.04}
          position={[-0.35, 0.35 + idx * 0.38, 0]}
          castShadow
        >
          <meshStandardMaterial
            color={idx % 2 === 0 ? '#6366F1' : '#818CF8'}
            emissive="#6366F1"
            emissiveIntensity={isActive ? 0.38 : 0.16}
            roughness={0.28}
            metalness={0.25}
          />
        </RoundedBox>
      ))}

      {/* Terminal Kiosk */}
      <RoundedBox args={[0.9, 1.35, 0.55]} radius={0.05} position={[0.68, 0.85, 0]} castShadow>
        <meshStandardMaterial color={isDark ? '#334155' : '#0F172A'} roughness={0.3} metalness={0.5} />
      </RoundedBox>
      <mesh position={[0.68, 1.18, 0.285]}>
        <planeGeometry args={[0.65, 0.45]} />
        <meshStandardMaterial color="#38BDF8" emissive="#38BDF8" emissiveIntensity={0.65} />
      </mesh>

      <StationLabel
        title="Sổ cái & Kiểm kê"
        metric="Append-only Ledger"
        color="#6366F1"
        isActive={isActive}
        isDark={isDark}
        y={2.7}
      />
    </group>
  );
}

export default function WarehouseDigitalTwinScene({
  zones,
  activeStation,
  selectedCategory,
  highlightedProduct,
  heatmapMode,
  themeMode,
  reducedMotion,
  last7dReceiptsCount,
  last7dIssuesCount,
  totalAlertCount,
  outOfStockCount,
  cameraRequest,
  onSelectStation,
  onSelectCategory,
  onUserInteract,
}: WarehouseDigitalTwinSceneProps) {
  const isDark = themeMode === 'dark';
  const bgHex = isDark ? '#0B1324' : '#EDF2F7';

  return (
    <Canvas
      shadows
      dpr={[1, 2]}
      camera={{ position: [0, 11.4, 15.2], fov: 40 }}
      className="h-full w-full"
    >
      <color attach="background" args={[bgHex]} />
      <fog attach="fog" args={[bgHex, 20, 42]} />

      {isDark ? (
        <>
          <ambientLight intensity={0.62} />
          <directionalLight
            position={[10, 16, 10]}
            intensity={1.15}
            castShadow
            shadow-mapSize-width={1024}
            shadow-mapSize-height={1024}
          />
          <pointLight position={[-8, 6, -4]} intensity={0.9} color="#2DD4BF" />
          <pointLight position={[8, 6, 4]} intensity={0.7} color="#38BDF8" />
        </>
      ) : (
        <>
          <hemisphereLight args={['#FFFFFF', '#CBD5E1', 1.1]} />
          <directionalLight
            position={[11, 18, 12]}
            intensity={1.35}
            castShadow
            shadow-mapSize-width={1024}
            shadow-mapSize-height={1024}
            shadow-camera-left={-14}
            shadow-camera-right={14}
            shadow-camera-top={12}
            shadow-camera-bottom={-12}
          />
          <directionalLight position={[-9, 8, -8]} intensity={0.35} color="#BAE6FD" />
        </>
      )}

      {/* Warehouse Campus Slab */}
      <RoundedBox args={[24, 0.24, 18]} radius={0.08} position={[0, -0.14, 0]} receiveShadow>
        <meshStandardMaterial color={isDark ? '#0F172A' : '#E2E8F0'} roughness={0.88} />
      </RoundedBox>

      <Grid
        position={[0, -0.01, 0]}
        args={[24, 18]}
        cellSize={0.8}
        cellThickness={0.55}
        cellColor={isDark ? '#1E293B' : '#CBD5E1'}
        sectionSize={3.2}
        sectionThickness={1.0}
        sectionColor={isDark ? '#14B8A6' : '#0D9488'}
        fadeDistance={30}
        fadeStrength={1}
      />

      {/* Central Storage Rack Frames + Single InstancedMesh for all Crates */}
      {zones.map((zone) => (
        <StorageRackFrame
          key={zone.category}
          zone={zone}
          totalRacks={zones.length}
          isSelected={selectedCategory === zone.category && activeStation === 'racks'}
          heatmapMode={heatmapMode}
          isDark={isDark}
          highlightedProduct={highlightedProduct}
          reducedMotion={reducedMotion}
          onSelect={() => onSelectCategory(zone.category)}
        />
      ))}
      <InstancedCrates
        zones={zones}
        heatmapMode={heatmapMode}
        selectedCategory={selectedCategory}
      />

      {/* 5 Supporting Interactive Stations */}
      <InboundDockStation
        isActive={activeStation === 'inbound'}
        isDark={isDark}
        receiptsCount={last7dReceiptsCount}
        onSelect={() => onSelectStation('inbound')}
      />
      <OutboundConveyorStation
        isActive={activeStation === 'outbound'}
        isDark={isDark}
        issuesCount={last7dIssuesCount}
        reducedMotion={reducedMotion}
        onSelect={() => onSelectStation('outbound')}
      />
      <AiVisionStation
        isActive={activeStation === 'ai-vision'}
        isDark={isDark}
        reducedMotion={reducedMotion}
        onSelect={() => onSelectStation('ai-vision')}
      />
      <AiAlertsCoreStation
        isActive={activeStation === 'ai-alerts'}
        isDark={isDark}
        totalAlertCount={totalAlertCount}
        outOfStockCount={outOfStockCount}
        reducedMotion={reducedMotion}
        onSelect={() => onSelectStation('ai-alerts')}
      />
      <LedgerTerminalStation
        isActive={activeStation === 'ledger'}
        isDark={isDark}
        onSelect={() => onSelectStation('ledger')}
      />

      <ContactShadows
        position={[0, 0.005, 0]}
        opacity={isDark ? 0.5 : 0.32}
        scale={24}
        blur={2.4}
        far={8}
      />

      <CameraRig
        cameraRequest={cameraRequest}
        reducedMotion={reducedMotion}
        onUserInteract={onUserInteract}
      />
    </Canvas>
  );
}

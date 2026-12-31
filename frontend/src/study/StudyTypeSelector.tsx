import { cn } from "@/lib/utils";
import { STUDY_TYPE_OPTIONS, type StudyType } from "./types";

export interface StudyTypeSelectorProps {
  value: StudyType;
  onChange: (value: StudyType) => void;
  disabled?: boolean;
}

export function StudyTypeSelector({
  value,
  onChange,
  disabled = false,
}: StudyTypeSelectorProps) {
  return (
    <div className="space-y-2">
      <span className="block text-sm font-medium">Tipo de estudo</span>
      <div className="grid grid-cols-2 gap-2">
        {STUDY_TYPE_OPTIONS.map((option) => (
          <button
            key={option.value}
            type="button"
            disabled={disabled}
            aria-pressed={value === option.value}
            onClick={() => onChange(option.value)}
            className={cn(
              "rounded-md border px-3 py-2 text-sm font-medium transition-colors",
              value === option.value
                ? "border-primary bg-primary text-primary-foreground"
                : "border-input bg-background hover:bg-accent",
            )}
          >
            {option.label}
          </button>
        ))}
      </div>
    </div>
  );
}
